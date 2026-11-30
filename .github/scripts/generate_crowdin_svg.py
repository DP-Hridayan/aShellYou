from __future__ import annotations

import argparse
import json
import os
from pathlib import Path
import sys
from typing import Any

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

from crowdin_app_progress import (  # noqa: E402
    DEFAULT_CROWDIN_CONFIG,
    DEFAULT_EXCLUDED_DIRS,
    fetch_app_progress,
    parse_crowdin_config,
)

DEFAULT_OUTPUT_DIR = "docs"

THEMES: dict[str, dict[str, str]] = {
    "light": {
        "bg": "#00000000",
        "text": "#1C1B1F",
        "bar_bg": "#E0E0E0",
        "red": "#B3261E",
        "green": "#0F6B0F",
    },
    "dark": {
        "bg": "#00000000",
        "text": "#ffffff",
        "bar_bg": "#2C2F33",
        "red": "#FFB4AB",
        "green": "#9EE69D",
    },
}


def _hex_to_rgb(hex_code: str) -> tuple[int, int, int]:
    return tuple(int(hex_code[i : i + 2], 16) for i in (1, 3, 5))  # type: ignore[return-value]


def _rgb_to_hex(rgb_tuple: tuple[int, int, int]) -> str:
    return "#{:02x}{:02x}{:02x}".format(*rgb_tuple)


def interpolate_color(progress: int, red_hex: str, green_hex: str) -> str:
    clamped = max(0, min(100, progress))
    red_rgb = _hex_to_rgb(red_hex)
    green_rgb = _hex_to_rgb(green_hex)
    mixed = tuple(int(r + (g - r) * (clamped / 100)) for r, g in zip(red_rgb, green_rgb))
    return _rgb_to_hex(mixed)  # type: ignore[arg-type]


def _escape_cdata(text: str) -> str:
    return text.replace("]]>", "]]]]><![CDATA[>")


def render_svg(entries: list[dict[str, Any]], theme: dict[str, str]) -> str:
    name_width = 150
    bar_width = 300
    percent_width = 150
    spacing = 30
    bar_height = 14
    width = name_width + bar_width + percent_width
    height = spacing * len(entries) + 20

    svg = [
        f'<svg xmlns="http://www.w3.org/2000/svg" width="{width}" height="{height}" style="background:{theme["bg"]}">',
        f'<style>text {{ font-family: sans-serif; font-size: 14px; fill: {theme["text"]}; }}</style>',
    ]

    y = 25
    for entry in entries:
        name = _escape_cdata(str(entry["languageName"]))
        progress = max(0, min(100, int(entry["translationProgress"])))
        filled = int((progress / 100) * bar_width)
        fill_color = interpolate_color(progress, theme["red"], theme["green"])

        svg.append(f'<text x="{name_width - 10}" y="{y}" text-anchor="end"><![CDATA[{name}]]></text>')
        svg.append(
            f'<rect x="{name_width}" y="{y - 14}" width="{bar_width}" height="{bar_height}" '
            f'fill="{theme["bar_bg"]}" rx="8" ry="8" />'
        )
        svg.append(
            f'<rect x="{name_width}" y="{y - 14}" width="{filled}" height="{bar_height}" '
            f'fill="{fill_color}" rx="8" ry="8" />'
        )
        svg.append(f'<text x="{name_width + bar_width + 10}" y="{y}" text-anchor="start">{progress}%</text>')

        y += spacing

    svg.append("</svg>")
    return "\n".join(svg)


def load_progress_from_file(input_path: Path) -> list[dict[str, Any]]:
    data = json.loads(input_path.read_text(encoding="utf-8"))
    if not isinstance(data, list) or not data:
        raise ValueError(f"Expected a non-empty JSON array in {input_path}")
    return data


def generate_svgs(entries: list[dict[str, Any]], output_dir: Path) -> list[Path]:
    if not entries:
        raise ValueError("Cannot generate translation SVGs from an empty progress list.")

    output_dir.mkdir(parents=True, exist_ok=True)
    written: list[Path] = []
    for theme_name, theme in THEMES.items():
        svg_path = output_dir / f"translations-{theme_name}.svg"
        svg_path.write_text(render_svg(entries, theme), encoding="utf-8")
        written.append(svg_path)
    return written


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description="Generate light and dark translation progress SVGs for README."
    )
    parser.add_argument(
        "--input",
        default=None,
        help="Optional path to pre-generated translation_progress.json; fetches live app progress if omitted.",
    )
    parser.add_argument(
        "--output-dir",
        default=DEFAULT_OUTPUT_DIR,
        help=f"Directory to write translations-{{light,dark}}.svg (default: {DEFAULT_OUTPUT_DIR})",
    )
    parser.add_argument(
        "--crowdin-config",
        default=DEFAULT_CROWDIN_CONFIG,
        help=f"Path to crowdin.yml when fetching live from Crowdin (default: {DEFAULT_CROWDIN_CONFIG})",
    )
    parser.add_argument(
        "--exclude-dir",
        action="append",
        dest="exclude_dirs",
        default=None,
        help="Crowdin folder name to exclude when fetching live (default: website)",
    )
    args = parser.parse_args(argv)

    if args.input:
        entries = load_progress_from_file(Path(args.input))
    else:
        token = os.environ.get("CROWDIN_PERSONAL_TOKEN", "")
        project_id = os.environ.get("CROWDIN_PROJECT_ID", "")
        excluded = tuple(args.exclude_dirs) if args.exclude_dirs else DEFAULT_EXCLUDED_DIRS
        config = parse_crowdin_config(Path(args.crowdin_config))
        entries = fetch_app_progress(
            token=token,
            project_id=project_id,
            config=config,
            excluded_dirs=excluded,
        )

    generate_svgs(entries, Path(args.output_dir))
    print("Material-colored SVGs for light and dark generated successfully!")
    return 0


if __name__ == "__main__":
    sys.exit(main())
