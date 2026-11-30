from __future__ import annotations

import argparse
from dataclasses import dataclass
import fnmatch
import json
import os
from pathlib import Path
import re
import sys
from typing import Any, Callable
import urllib.error
import urllib.parse
import urllib.request

API_BASE_URL = "https://api.crowdin.com/api/v2"
DEFAULT_PAGE_LIMIT = 500
DEFAULT_TIMEOUT_SECONDS = 30
DEFAULT_CROWDIN_CONFIG = "crowdin.yml"
DEFAULT_OUTPUT_PATH = "app/src/main/assets/crowdin/translation_progress.json"
DEFAULT_EXCLUDED_DIRS = ("website",)

JsonFetcher = Callable[[str, dict[str, str], dict[str, Any] | None], dict[str, Any]]


@dataclass(frozen=True)
class CrowdinConfig:
    sources: tuple[str, ...]
    preserve_hierarchy: bool = False


def _strip_yaml_comment(line: str) -> str:
    in_single = False
    in_double = False
    for index, char in enumerate(line):
        if char == "'" and not in_double:
            in_single = not in_single
        elif char == '"' and not in_single:
            in_double = not in_double
        elif char == "#" and not in_single and not in_double:
            if index == 0 or line[index - 1].isspace():
                return line[:index]
    return line


def _unquote(value: str) -> str:
    trimmed = value.strip()
    if len(trimmed) >= 2 and (
        (trimmed[0] == '"' and trimmed[-1] == '"')
        or (trimmed[0] == "'" and trimmed[-1] == "'")
    ):
        return trimmed[1:-1].strip()
    return trimmed


def _normalize_relative_path(raw_path: str) -> str:
    cleaned = raw_path.strip().replace("\\", "/")
    while cleaned.startswith("./"):
        cleaned = cleaned[2:]
    return re.sub(r"/+", "/", cleaned).lstrip("/")


def parse_crowdin_config(config_path: Path) -> CrowdinConfig:
    if not config_path.is_file():
        raise FileNotFoundError(f"Crowdin config file not found: {config_path}")

    sources: list[str] = []
    preserve_hierarchy = False
    in_files_section = False

    for raw_line in config_path.read_text(encoding="utf-8").splitlines():
        line = _strip_yaml_comment(raw_line).rstrip()
        if not line.strip():
            continue

        indent = len(line) - len(line.lstrip(" "))
        stripped = line.strip()

        if indent == 0:
            in_files_section = stripped.startswith("files:")
            if stripped.startswith("preserve_hierarchy:"):
                raw_val = _unquote(stripped.split(":", 1)[1]).lower()
                preserve_hierarchy = raw_val in {"true", "yes", "1"}
            continue

        if in_files_section:
            if stripped.startswith("preserve_hierarchy:"):
                raw_val = _unquote(stripped.split(":", 1)[1]).lower()
                preserve_hierarchy = raw_val in {"true", "yes", "1"}
                continue

            match = re.match(r"^(?:-\s+)?source:\s*(.+)$", stripped)
            if match:
                normalized = _normalize_relative_path(_unquote(match.group(1)))
                if normalized:
                    sources.append(normalized)

    if not sources:
        raise ValueError(f"No 'source' entries found under 'files:' in {config_path}")

    return CrowdinConfig(
        sources=tuple(sources),
        preserve_hierarchy=preserve_hierarchy,
    )


def default_http_get_json(
    url: str,
    headers: dict[str, str],
    params: dict[str, Any] | None = None,
) -> dict[str, Any]:
    full_url = url
    if params:
        query = urllib.parse.urlencode(params)
        separator = "&" if "?" in url else "?"
        full_url = f"{url}{separator}{query}"

    request = urllib.request.Request(full_url, headers=headers, method="GET")
    try:
        with urllib.request.urlopen(request, timeout=DEFAULT_TIMEOUT_SECONDS) as response:
            body = response.read().decode("utf-8")
            return json.loads(body)
    except urllib.error.HTTPError as exc:
        error_body = exc.read().decode("utf-8", errors="replace")
        raise RuntimeError(
            f"Crowdin API request failed ({exc.code} {exc.reason}) for {full_url}: {error_body}"
        ) from exc
    except urllib.error.URLError as exc:
        raise RuntimeError(f"Crowdin API network error for {full_url}: {exc.reason}") from exc


def paginate(
    fetcher: JsonFetcher,
    url: str,
    headers: dict[str, str],
    limit: int = DEFAULT_PAGE_LIMIT,
) -> list[dict[str, Any]]:
    items: list[dict[str, Any]] = []
    offset = 0

    while True:
        payload = fetcher(url, headers, {"limit": limit, "offset": offset})
        batch = payload.get("data", [])
        if not batch:
            break
        items.extend(batch)
        if len(batch) < limit:
            break
        offset += limit

    return items


def _normalize_crowdin_path(raw_path: str) -> str:
    cleaned = re.sub(r"/+", "/", raw_path.strip().replace("\\", "/"))
    if not cleaned.startswith("/"):
        cleaned = f"/{cleaned}"
    return cleaned


def _resolve_directory_path(
    dir_id: int | None,
    dirs_by_id: dict[int, dict[str, Any]],
) -> str:
    if dir_id is None or dir_id not in dirs_by_id:
        return ""

    direct_path = dirs_by_id[dir_id].get("path")
    if direct_path:
        return _normalize_crowdin_path(direct_path).rstrip("/")

    segments: list[str] = []
    visited: set[int] = set()
    current_id: int | None = dir_id
    while current_id is not None and current_id in dirs_by_id and current_id not in visited:
        visited.add(current_id)
        directory = dirs_by_id[current_id]
        name = str(directory.get("name", "")).strip("/")
        if name:
            segments.append(name)
        current_id = directory.get("directoryId")

    if not segments:
        return ""
    return "/" + "/".join(reversed(segments))


def _resolve_file_path(
    file_data: dict[str, Any],
    dirs_by_id: dict[int, dict[str, Any]],
) -> str:
    raw_path = file_data.get("path")
    if raw_path:
        return _normalize_crowdin_path(str(raw_path))

    dir_path = _resolve_directory_path(file_data.get("directoryId"), dirs_by_id)
    file_name = str(file_data.get("name", "")).lstrip("/")
    return _normalize_crowdin_path(f"{dir_path}/{file_name}")


def _is_excluded_file(
    file_data: dict[str, Any],
    file_path: str,
    dirs_by_id: dict[int, dict[str, Any]],
    excluded_dirs: set[str],
) -> bool:
    if not excluded_dirs:
        return False

    segments = [seg.lower() for seg in file_path.strip("/").split("/") if seg]
    dir_segments = segments[:-1]
    if any(seg in excluded_dirs for seg in dir_segments):
        return True

    visited: set[int] = set()
    current_id = file_data.get("directoryId")
    while current_id is not None and current_id in dirs_by_id and current_id not in visited:
        visited.add(current_id)
        directory = dirs_by_id[current_id]
        dir_name = str(directory.get("name", "")).strip("/").lower()
        if dir_name in excluded_dirs:
            return True
        current_id = directory.get("directoryId")

    return False


def _matches_app_source(
    file_data: dict[str, Any],
    file_path: str,
    config: CrowdinConfig,
) -> bool:
    status = file_data.get("status")
    if status is not None and status != "active":
        return False

    rel_path = file_path.lstrip("/")
    file_name = str(file_data.get("name") or rel_path.rsplit("/", 1)[-1])

    for source in config.sources:
        if fnmatch.fnmatch(rel_path, source):
            return True

        if not config.preserve_hierarchy:
            source_basename = source.rsplit("/", 1)[-1]
            if fnmatch.fnmatch(file_name, source_basename) or rel_path.endswith(f"/{source}"):
                return True

    return False


def select_app_files(
    files: list[dict[str, Any]],
    directories: list[dict[str, Any]],
    config: CrowdinConfig,
    excluded_dirs: tuple[str, ...] = DEFAULT_EXCLUDED_DIRS,
) -> list[dict[str, Any]]:
    dirs_by_id: dict[int, dict[str, Any]] = {}
    for entry in directories:
        dir_data = entry.get("data", entry)
        if "id" in dir_data:
            dirs_by_id[dir_data["id"]] = dir_data

    normalized_excluded = {
        d.strip("/").lower()
        for d in excluded_dirs
        if d.strip("/")
    }

    matched: list[dict[str, Any]] = []
    discovered_paths: list[str] = []

    for entry in files:
        file_data = entry.get("data", entry)
        file_path = _resolve_file_path(file_data, dirs_by_id)
        discovered_paths.append(file_path)

        if _is_excluded_file(file_data, file_path, dirs_by_id, normalized_excluded):
            continue
        if _matches_app_source(file_data, file_path, config):
            matched.append(file_data)

    if not matched:
        raise RuntimeError(
            "No Crowdin app source files matched "
            f"sources={list(config.sources)} (excluded={sorted(normalized_excluded)}). "
            f"Discovered project files: {discovered_paths}"
        )

    return matched


def _compute_percentage(numerator: int, denominator: int) -> int:
    if denominator <= 0:
        return 0
    return max(0, min(100, (numerator * 100) // denominator))


def _aggregate_language_progress(
    language_id: str,
    per_file_progress: list[dict[str, dict[str, Any]]],
) -> tuple[int, int] | None:
    entries = [
        file_map[language_id]
        for file_map in per_file_progress
        if language_id in file_map
    ]
    if not entries:
        return None

    if len(entries) == 1 and len(per_file_progress) == 1:
        single = entries[0]
        return (
            int(single.get("translationProgress", 0)),
            int(single.get("approvalProgress", 0)),
        )

    words_total = sum(int((e.get("words") or {}).get("total", 0)) for e in entries)
    words_translated = sum(int((e.get("words") or {}).get("translated", 0)) for e in entries)
    words_approved = sum(int((e.get("words") or {}).get("approved", 0)) for e in entries)

    if words_total > 0:
        return (
            _compute_percentage(words_translated, words_total),
            _compute_percentage(words_approved, words_total),
        )

    phrases_total = sum(int((e.get("phrases") or {}).get("total", 0)) for e in entries)
    phrases_translated = sum(int((e.get("phrases") or {}).get("translated", 0)) for e in entries)
    phrases_approved = sum(int((e.get("phrases") or {}).get("approved", 0)) for e in entries)

    return (
        _compute_percentage(phrases_translated, phrases_total),
        _compute_percentage(phrases_approved, phrases_total),
    )


def fetch_app_progress(
    token: str,
    project_id: str,
    config: CrowdinConfig,
    excluded_dirs: tuple[str, ...] = DEFAULT_EXCLUDED_DIRS,
    fetcher: JsonFetcher = default_http_get_json,
) -> list[dict[str, Any]]:
    if not token:
        raise ValueError("CROWDIN_PERSONAL_TOKEN is required.")
    if not project_id:
        raise ValueError("CROWDIN_PROJECT_ID is required.")

    headers = {
        "Authorization": f"Bearer {token}",
        "Accept": "application/json",
    }

    directories = paginate(
        fetcher,
        f"{API_BASE_URL}/projects/{project_id}/directories",
        headers,
    )
    files = paginate(
        fetcher,
        f"{API_BASE_URL}/projects/{project_id}/files",
        headers,
    )
    matched_files = select_app_files(
        files=files,
        directories=directories,
        config=config,
        excluded_dirs=excluded_dirs,
    )

    project_languages = paginate(
        fetcher,
        f"{API_BASE_URL}/projects/{project_id}/languages/progress",
        headers,
    )

    per_file_progress: list[dict[str, dict[str, Any]]] = []
    for file_data in matched_files:
        file_id = file_data["id"]
        file_entries = paginate(
            fetcher,
            f"{API_BASE_URL}/projects/{project_id}/files/{file_id}/languages/progress",
            headers,
        )
        file_map: dict[str, dict[str, Any]] = {}
        for item in file_entries:
            entry_data = item.get("data", item)
            lang_id = entry_data.get("languageId")
            if lang_id:
                file_map[str(lang_id)] = entry_data
        per_file_progress.append(file_map)

    results: list[dict[str, Any]] = []
    for item in project_languages:
        entry_data = item.get("data", item)
        language_meta = entry_data.get("language") or {}
        language_id = str(entry_data.get("languageId") or language_meta.get("id") or "")
        if not language_id:
            continue

        progress = _aggregate_language_progress(language_id, per_file_progress)
        if progress is None:
            continue

        translation_progress, approval_progress = progress
        results.append(
            {
                "languageId": language_id,
                "languageName": str(language_meta.get("name") or language_id),
                "androidCode": str(language_meta.get("androidCode") or ""),
                "editorCode": str(language_meta.get("editorCode") or ""),
                "locale": str(language_meta.get("locale") or ""),
                "translationProgress": translation_progress,
                "approvalProgress": approval_progress,
            }
        )

    if not results:
        raise RuntimeError(
            "Crowdin returned no target language progress entries for matched app files "
            f"{[f.get('path') or f.get('name') for f in matched_files]}."
        )

    return results


def write_progress_json(entries: list[dict[str, Any]], output_path: Path) -> None:
    output_path.parent.mkdir(parents=True, exist_ok=True)
    serialized = json.dumps(entries, indent=2, ensure_ascii=False) + "\n"
    output_path.write_text(serialized, encoding="utf-8")


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description="Fetch Crowdin translation progress scoped to Android app source files only."
    )
    parser.add_argument(
        "--crowdin-config",
        default=DEFAULT_CROWDIN_CONFIG,
        help=f"Path to crowdin.yml (default: {DEFAULT_CROWDIN_CONFIG})",
    )
    parser.add_argument(
        "--output",
        default=DEFAULT_OUTPUT_PATH,
        help=f"Output JSON file path (default: {DEFAULT_OUTPUT_PATH})",
    )
    parser.add_argument(
        "--exclude-dir",
        action="append",
        dest="exclude_dirs",
        default=None,
        help="Crowdin folder name to exclude (can be repeated; default: website)",
    )
    args = parser.parse_args(argv)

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
    output_path = Path(args.output)
    write_progress_json(entries, output_path)
    print(f"Wrote app-only progress for {len(entries)} languages to {output_path}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
