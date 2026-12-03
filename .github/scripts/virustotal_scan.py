#!/usr/bin/env python3
"""Upload/lookup a release APK on VirusTotal v3, render a summary, and fail if not green."""

from __future__ import annotations

import glob
import hashlib
import json
import os
import subprocess
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path
from typing import Any

VT_BASE_URL = "https://www.virustotal.com/api/v3"
DIRECT_UPLOAD_LIMIT_BYTES = 31 * 1024 * 1024
MAX_UPLOAD_LIMIT_BYTES = 650 * 1024 * 1024
POLL_INTERVAL_SECONDS = 25
MAX_POLL_ATTEMPTS = 48
RATE_LIMIT_BACKOFF_SECONDS = 60
APK_GLOB = os.environ.get("APK_GLOB", "app/build/outputs/apk/github/release/*.apk")
REPORT_OUTPUT_PATH = Path(os.environ.get("VT_REPORT_PATH", "build/virustotal-report.json"))


class VirusTotalError(RuntimeError):
    """Raised when VirusTotal communication fails unexpectedly."""


def find_release_apk(pattern: str) -> Path:
    candidates = [
        Path(p)
        for p in sorted(glob.glob(pattern))
        if not p.endswith("-unsigned.apk")
    ]
    if not candidates:
        candidates = [Path(p) for p in sorted(glob.glob(pattern))]
    if len(candidates) != 1:
        raise VirusTotalError(f"Expected 1 release APK matching '{pattern}', found: {candidates}")
    return candidates[0]


def compute_sha256(file_path: Path) -> str:
    digest = hashlib.sha256()
    with file_path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def format_size(num_bytes: int) -> str:
    mib = num_bytes / (1024 * 1024)
    return f"{mib:.2f} MiB ({num_bytes:,} bytes)"


def escape_md(value: str) -> str:
    return value.replace("|", "\\|").replace("`", "'").replace("\n", " ").strip()


def api_request(
    method: str,
    url: str,
    api_key: str,
    retries: int = 5,
) -> tuple[int, dict[str, Any]]:
    headers = {
        "x-apikey": api_key,
        "accept": "application/json",
    }
    for attempt in range(1, retries + 1):
        req = urllib.request.Request(url, method=method, headers=headers)
        try:
            with urllib.request.urlopen(req, timeout=60) as resp:
                raw = resp.read().decode("utf-8")
                return resp.status, json.loads(raw) if raw else {}
        except urllib.error.HTTPError as err:
            raw_body = err.read().decode("utf-8", errors="replace")
            if err.code == 404:
                return 404, json.loads(raw_body) if raw_body.strip().startswith("{") else {}
            if err.code in (429, 500, 502, 503, 504) and attempt < retries:
                retry_after = err.headers.get("Retry-After") if err.headers else None
                wait_seconds = (
                    int(retry_after)
                    if retry_after and retry_after.isdigit()
                    else RATE_LIMIT_BACKOFF_SECONDS
                )
                print(
                    f"[VT] HTTP {err.code} from {url}; retrying in {wait_seconds}s "
                    f"(attempt {attempt}/{retries})..."
                )
                time.sleep(wait_seconds)
                continue
            raise VirusTotalError(f"HTTP {err.code} on {method} {url}: {raw_body}") from err
        except urllib.error.URLError as err:
            if attempt < retries:
                print(f"[VT] Network error on {url}: {err.reason}; retrying in 15s...")
                time.sleep(15)
                continue
            raise VirusTotalError(f"Network error on {method} {url}: {err.reason}") from err
    raise VirusTotalError(f"Exhausted retries calling {method} {url}")


def upload_via_curl(
    upload_url: str,
    apk_path: Path,
    api_key: str,
    retries: int = 4,
) -> tuple[int, dict[str, Any]]:
    cmd = [
        "curl",
        "--silent",
        "--show-error",
        "--max-time",
        "600",
        "-X",
        "POST",
        upload_url,
        "-H",
        f"x-apikey: {api_key}",
        "-H",
        "accept: application/json",
        "-F",
        f"file=@{apk_path}",
        "--write-out",
        "\n%{http_code}",
    ]
    for attempt in range(1, retries + 1):
        proc = subprocess.run(cmd, capture_output=True, text=True, check=False)
        lines = proc.stdout.rstrip().splitlines()
        status_code = int(lines[-1]) if lines and lines[-1].isdigit() else 0
        body_text = "\n".join(lines[:-1]) if lines and lines[-1].isdigit() else proc.stdout
        parsed = json.loads(body_text) if body_text.strip().startswith("{") else {}

        if proc.returncode == 0 and status_code in (200, 413):
            return status_code, parsed

        if (status_code in (429, 500, 502, 503, 504) or proc.returncode != 0) and attempt < retries:
            print(
                f"[VT] Upload attempt {attempt}/{retries} hit exit={proc.returncode}, "
                f"status={status_code}; retrying in {RATE_LIMIT_BACKOFF_SECONDS}s..."
            )
            time.sleep(RATE_LIMIT_BACKOFF_SECONDS)
            continue

        if proc.returncode != 0:
            raise VirusTotalError(
                f"Upload failed (exit={proc.returncode}, status={status_code}): "
                f"{body_text or proc.stderr}"
            )
        return status_code, parsed
    raise VirusTotalError(f"Exhausted upload retries for {upload_url}")


def submit_apk(apk_path: Path, apk_size: int, api_key: str) -> tuple[str, str]:
    if apk_size > MAX_UPLOAD_LIMIT_BYTES:
        raise VirusTotalError(
            f"APK size {apk_size} exceeds VirusTotal maximum upload limit ({MAX_UPLOAD_LIMIT_BYTES} bytes)."
        )

    use_upload_url = apk_size > DIRECT_UPLOAD_LIMIT_BYTES
    upload_mode = "upload_url (>31 MiB)" if use_upload_url else "direct (/files)"

    if not use_upload_url:
        status, payload = upload_via_curl(f"{VT_BASE_URL}/files", apk_path, api_key)
        if status == 413:
            print("[VT] Direct /files returned HTTP 413; switching to /files/upload_url...")
            use_upload_url = True
            upload_mode = "upload_url (413 fallback)"
        elif status >= 400:
            raise VirusTotalError(f"Direct /files upload failed with HTTP {status}: {payload}")
        else:
            analysis_id = payload.get("data", {}).get("id")
            if not analysis_id:
                raise VirusTotalError(f"Missing analysis ID in upload response: {payload}")
            return analysis_id, upload_mode

    _, url_payload = api_request("GET", f"{VT_BASE_URL}/files/upload_url", api_key)
    special_upload_url = url_payload.get("data")
    if not isinstance(special_upload_url, str) or not special_upload_url.startswith("https://"):
        raise VirusTotalError(f"Unexpected /files/upload_url payload: {url_payload}")

    status, payload = upload_via_curl(special_upload_url, apk_path, api_key)
    if status >= 400:
        raise VirusTotalError(f"Upload via upload_url failed with HTTP {status}: {payload}")
    analysis_id = payload.get("data", {}).get("id")
    if not analysis_id:
        raise VirusTotalError(f"Missing analysis ID in upload_url response: {payload}")
    return analysis_id, upload_mode


def poll_analysis(analysis_id: str, api_key: str) -> dict[str, Any]:
    analysis_url = f"{VT_BASE_URL}/analyses/{analysis_id}"
    for attempt in range(1, MAX_POLL_ATTEMPTS + 1):
        print(f"[VT] Waiting {POLL_INTERVAL_SECONDS}s before poll {attempt}/{MAX_POLL_ATTEMPTS}...")
        time.sleep(POLL_INTERVAL_SECONDS)
        status_code, payload = api_request("GET", analysis_url, api_key)
        if status_code != 200:
            raise VirusTotalError(f"Unexpected status {status_code} polling analysis: {payload}")
        attrs = payload.get("data", {}).get("attributes", {})
        scan_status = attrs.get("status", "unknown")
        stats = attrs.get("stats", {})
        print(
            f"[VT] Poll {attempt}: status={scan_status}, "
            f"malicious={stats.get('malicious', 0)}, suspicious={stats.get('suspicious', 0)}, "
            f"undetected={stats.get('undetected', 0)}, harmless={stats.get('harmless', 0)}"
        )
        if scan_status == "completed":
            return payload
    raise VirusTotalError(
        f"Timed out waiting for VirusTotal analysis '{analysis_id}' after "
        f"{MAX_POLL_ATTEMPTS * POLL_INTERVAL_SECONDS}s."
    )


def extract_stats_and_results(
    payload: dict[str, Any],
) -> tuple[dict[str, int], dict[str, dict[str, Any]], int | None]:
    attrs = payload.get("data", {}).get("attributes", {})
    if "last_analysis_stats" in attrs:
        stats = attrs.get("last_analysis_stats", {}) or {}
        results = attrs.get("last_analysis_results", {}) or {}
        analysis_date = attrs.get("last_analysis_date")
    else:
        stats = attrs.get("stats", {}) or {}
        results = attrs.get("results", {}) or {}
        analysis_date = attrs.get("date")
    normalized_stats = {k: int(v) for k, v in stats.items() if isinstance(v, (int, float))}
    return normalized_stats, results, analysis_date


def scan_apk(apk_path: Path, sha256: str, api_key: str, force_rescan: bool) -> tuple[str, dict[str, Any]]:
    apk_size = apk_path.stat().st_size
    file_url = f"{VT_BASE_URL}/files/{sha256}"
    status_code, existing_payload = api_request("GET", file_url, api_key)

    if status_code == 200:
        if force_rescan:
            print("[VT] Existing report found, forcing fresh re-analysis...")
            _, analyse_payload = api_request("POST", f"{file_url}/analyse", api_key)
            analysis_id = analyse_payload.get("data", {}).get("id")
            if not analysis_id:
                raise VirusTotalError(f"Missing analysis ID on /analyse response: {analyse_payload}")
            return "Forced re-analysis", poll_analysis(analysis_id, api_key)

        stats, _, _ = extract_stats_and_results(existing_payload)
        if sum(stats.values()) > 0:
            print("[VT] Existing VirusTotal report found for this exact SHA-256.")
            return "Existing report (SHA-256 cache)", existing_payload
        print("[VT] Existing VirusTotal entry has empty stats; uploading for fresh analysis...")

    print(f"[VT] Submitting APK ({format_size(apk_size)})...")
    analysis_id, upload_mode = submit_apk(apk_path, apk_size, api_key)
    print(f"[VT] Submitted via {upload_mode}; analysis ID: {analysis_id}")
    return f"Fresh scan via {upload_mode}", poll_analysis(analysis_id, api_key)


def build_vendor_rows(results: dict[str, dict[str, Any]]) -> tuple[list[dict[str, str]], list[dict[str, str]]]:
    priority = {"malicious": 0, "suspicious": 1, "undetected": 2, "harmless": 3}
    all_rows: list[dict[str, str]] = []
    flagged: list[dict[str, str]] = []
    for engine, detail in sorted(
        results.items(),
        key=lambda kv: (
            priority.get(str((kv[1] or {}).get("category", "")).lower(), 4),
            kv[0].lower(),
        ),
    ):
        detail = detail or {}
        category = str(detail.get("category") or "unknown").lower()
        row = {
            "engine": str(detail.get("engine_name") or engine),
            "category": category,
            "result": str(detail.get("result") or "-"),
            "version": str(detail.get("engine_version") or "-"),
        }
        all_rows.append(row)
        if category in ("malicious", "suspicious"):
            flagged.append(row)
    return flagged, all_rows


def format_console_report(
    apk_path: Path,
    apk_size: int,
    sha256: str,
    scan_source: str,
    stats: dict[str, int],
    flagged: list[dict[str, str]],
    analysis_date: int | None,
) -> tuple[str, bool]:
    malicious = stats.get("malicious", 0)
    suspicious = stats.get("suspicious", 0)
    harmless = stats.get("harmless", 0)
    undetected = stats.get("undetected", 0)
    timeout = stats.get("timeout", 0) + stats.get("confirmed-timeout", 0)
    failure = stats.get("failure", 0)
    unsupported = stats.get("type-unsupported", 0)
    total_engines = sum(stats.values())
    scanned_engines = malicious + suspicious + harmless + undetected
    is_green = scanned_engines > 0 and malicious == 0 and suspicious == 0
    verdict = "GREEN (CLEAN)" if is_green else "FAILED (NOT GREEN)"
    gui_url = f"https://www.virustotal.com/gui/file/{sha256}"
    timestamp_str = (
        time.strftime("%Y-%m-%d %H:%M:%S UTC", time.gmtime(analysis_date))
        if isinstance(analysis_date, int)
        else "Unknown"
    )

    lines = [
        "=" * 78,
        f"VirusTotal Release APK Scan: {verdict}",
        "=" * 78,
        f"APK File     : {apk_path}",
        f"APK Size     : {format_size(apk_size)}",
        f"SHA-256      : {sha256}",
        f"Scan Source  : {scan_source}",
        f"Analyzed At  : {timestamp_str}",
        f"Report URL   : {gui_url}",
        "-" * 78,
        f"Detections   : {malicious} malicious | {suspicious} suspicious | "
        f"{undetected} undetected | {harmless} harmless",
        f"Other Status : {timeout} timeout | {failure} failure | {unsupported} type-unsupported "
        f"(total responses: {total_engines})",
    ]
    if flagged:
        lines.append("-" * 78)
        lines.append(f"{'Engine':<28} | {'Category':<12} | {'Verdict':<24} | Version")
        lines.append("-" * 78)
        for row in flagged:
            lines.append(
                f"{row['engine']:<28} | {row['category']:<12} | "
                f"{row['result']:<24} | {row['version']}"
            )
    lines.append("=" * 78)
    return "\n".join(lines), is_green


def write_step_summary(
    summary_path: str | None,
    apk_path: Path,
    apk_size: int,
    sha256: str,
    scan_source: str,
    stats: dict[str, int],
    flagged: list[dict[str, str]],
    all_rows: list[dict[str, str]],
    analysis_date: int | None,
    is_green: bool,
) -> None:
    if not summary_path:
        return
    malicious = stats.get("malicious", 0)
    suspicious = stats.get("suspicious", 0)
    harmless = stats.get("harmless", 0)
    undetected = stats.get("undetected", 0)
    timeout = stats.get("timeout", 0) + stats.get("confirmed-timeout", 0)
    failure = stats.get("failure", 0)
    unsupported = stats.get("type-unsupported", 0)
    total_engines = sum(stats.values())
    scanned_engines = malicious + suspicious + harmless + undetected
    gui_url = f"https://www.virustotal.com/gui/file/{sha256}"
    timestamp_str = (
        time.strftime("%Y-%m-%d %H:%M:%S UTC", time.gmtime(analysis_date))
        if isinstance(analysis_date, int)
        else "Unknown"
    )
    badge = "✅ Clean (Green)" if is_green else f"❌ Flagged ({malicious + suspicious} detections)"

    md = [
        f"## {badge} — VirusTotal Release APK Report",
        "",
        "| Field | Value |",
        "|---|---|",
        f"| **APK** | `{apk_path.name}` |",
        f"| **Size** | `{format_size(apk_size)}` |",
        f"| **SHA-256** | `{sha256}` |",
        f"| **Scan Source** | {escape_md(scan_source)} |",
        f"| **Analyzed At** | {timestamp_str} |",
        f"| **Detections** | **{malicious + suspicious} / {scanned_engines}** scanned vendors |",
        f"| **VirusTotal Report** | [{sha256[:16]}...]({gui_url}) |",
        "",
        "### Detection Breakdown",
        "",
        "| Malicious | Suspicious | Undetected | Harmless | Timeout | Failure | Unsupported | Total |",
        "|---:|---:|---:|---:|---:|---:|---:|---:|",
        f"| {malicious} | {suspicious} | {undetected} | {harmless} | "
        f"{timeout} | {failure} | {unsupported} | {total_engines} |",
        "",
    ]
    if flagged:
        md.extend(
            [
                "### Flagged Vendors",
                "",
                "| Vendor | Category | Signature / Result | Engine Version |",
                "|---|---|---|---|",
            ]
        )
        for row in flagged:
            md.append(
                f"| `{escape_md(row['engine'])}` | `{escape_md(row['category'])}` | "
                f"`{escape_md(row['result'])}` | `{escape_md(row['version'])}` |"
            )
        md.append("")
    elif is_green:
        md.append("> All responding security vendors reported **0 malicious** and **0 suspicious** verdicts.")
        md.append("")
    else:
        md.append("> Scan completed with no active vendor verdicts (`scanned_engines == 0`).")
        md.append("")

    if all_rows:
        md.extend(
            [
                "<details>",
                f"<summary>All Vendor Verdicts ({len(all_rows)} engines)</summary>",
                "",
                "| Vendor | Category | Signature / Result | Engine Version |",
                "|---|---|---|---|",
            ]
        )
        for row in all_rows:
            md.append(
                f"| `{escape_md(row['engine'])}` | `{escape_md(row['category'])}` | "
                f"`{escape_md(row['result'])}` | `{escape_md(row['version'])}` |"
            )
        md.extend(["", "</details>", ""])

    with Path(summary_path).open("a", encoding="utf-8") as handle:
        handle.write("\n".join(md) + "\n")


def main() -> int:
    api_key = os.environ.get("API_KEY_VIRUSTOTAL", "").strip()
    if not api_key:
        print("::error::API_KEY_VIRUSTOTAL secret is missing or empty.", file=sys.stderr)
        return 1

    force_rescan = os.environ.get("FORCE_RESCAN", "false").strip().lower() == "true"
    apk_path = find_release_apk(APK_GLOB)
    apk_size = apk_path.stat().st_size
    sha256 = compute_sha256(apk_path)

    scan_source, payload = scan_apk(apk_path, sha256, api_key, force_rescan)
    REPORT_OUTPUT_PATH.parent.mkdir(parents=True, exist_ok=True)
    REPORT_OUTPUT_PATH.write_text(json.dumps(payload, indent=2), encoding="utf-8")

    stats, results, analysis_date = extract_stats_and_results(payload)
    flagged, all_rows = build_vendor_rows(results)
    console_report, is_green = format_console_report(
        apk_path=apk_path,
        apk_size=apk_size,
        sha256=sha256,
        scan_source=scan_source,
        stats=stats,
        flagged=flagged,
        analysis_date=analysis_date,
    )
    print(console_report)

    write_step_summary(
        summary_path=os.environ.get("GITHUB_STEP_SUMMARY"),
        apk_path=apk_path,
        apk_size=apk_size,
        sha256=sha256,
        scan_source=scan_source,
        stats=stats,
        flagged=flagged,
        all_rows=all_rows,
        analysis_date=analysis_date,
        is_green=is_green,
    )

    if not is_green:
        malicious = stats.get("malicious", 0)
        suspicious = stats.get("suspicious", 0)
        print(
            f"::error::VirusTotal scan is not green "
            f"(malicious={malicious}, suspicious={suspicious}). "
            f"See https://www.virustotal.com/gui/file/{sha256}",
            file=sys.stderr,
        )
        return 1
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except VirusTotalError as err:
        print(f"::error::{err}", file=sys.stderr)
        sys.exit(1)
