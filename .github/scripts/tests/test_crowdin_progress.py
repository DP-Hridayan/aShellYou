from __future__ import annotations

import json
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch

SCRIPTS_DIR = Path(__file__).resolve().parents[1]
if str(SCRIPTS_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPTS_DIR))

import crowdin_app_progress as cap  # noqa: E402
import generate_crowdin_svg as gcs  # noqa: E402

REPO_ROOT = Path(__file__).resolve().parents[3]


class ParseCrowdinConfigTests(unittest.TestCase):
    def test_parses_repo_crowdin_yml(self) -> None:
        config = cap.parse_crowdin_config(REPO_ROOT / "crowdin.yml")
        self.assertEqual(
            config.sources,
            ("core/resources/src/main/res/values/strings.xml",),
        )
        self.assertFalse(config.preserve_hierarchy)

    def test_parses_multiple_sources_and_preserve_hierarchy(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            yml_path = Path(tmp) / "crowdin.yml"
            yml_path.write_text(
                "\n".join(
                    [
                        "preserve_hierarchy: true # keep directory structure",
                        "files:",
                        '  - source: "/core/resources/src/main/res/values/strings.xml"',
                        "    translation: /core/resources/src/main/res/values-%android_code%/%original_file_name%",
                        "  - source: './fastlane/metadata/android/en-US/short_description.txt' # second",
                    ]
                ),
                encoding="utf-8",
            )
            config = cap.parse_crowdin_config(yml_path)
            self.assertTrue(config.preserve_hierarchy)
            self.assertEqual(
                config.sources,
                (
                    "core/resources/src/main/res/values/strings.xml",
                    "fastlane/metadata/android/en-US/short_description.txt",
                ),
            )


class SelectAppFilesTests(unittest.TestCase):
    def setUp(self) -> None:
        self.config = cap.CrowdinConfig(
            sources=("core/resources/src/main/res/values/strings.xml",),
            preserve_hierarchy=False,
        )

    def test_excludes_website_folder_even_if_named_strings_xml(self) -> None:
        directories = [
            {"data": {"id": 10, "name": "website", "directoryId": None, "path": "/website"}},
            {"data": {"id": 11, "name": "en", "directoryId": 10, "path": "/website/en"}},
        ]
        files = [
            {
                "data": {
                    "id": 1,
                    "name": "strings.xml",
                    "directoryId": None,
                    "path": "/strings.xml",
                    "status": "active",
                }
            },
            {
                "data": {
                    "id": 2,
                    "name": "common.json",
                    "directoryId": 10,
                    "path": "/website/common.json",
                    "status": "active",
                }
            },
            {
                "data": {
                    "id": 3,
                    "name": "strings.xml",
                    "directoryId": 11,
                    "path": "/website/en/strings.xml",
                    "status": "active",
                }
            },
        ]

        matched = cap.select_app_files(files, directories, self.config)
        self.assertEqual([f["id"] for f in matched], [1])

    def test_excludes_website_ancestor_when_file_path_omitted(self) -> None:
        directories = [
            {"data": {"id": 20, "name": "website", "directoryId": None}},
            {"data": {"id": 21, "name": "nested", "directoryId": 20}},
        ]
        files = [
            {"data": {"id": 1, "name": "strings.xml", "directoryId": None}},
            {"data": {"id": 2, "name": "strings.xml", "directoryId": 21}},
        ]

        matched = cap.select_app_files(files, directories, self.config)
        self.assertEqual([f["id"] for f in matched], [1])

    def test_preserve_hierarchy_matches_full_path_only(self) -> None:
        config = cap.CrowdinConfig(
            sources=("core/resources/src/main/res/values/strings.xml",),
            preserve_hierarchy=True,
        )
        files = [
            {
                "data": {
                    "id": 1,
                    "name": "strings.xml",
                    "directoryId": None,
                    "path": "/other/strings.xml",
                }
            },
            {
                "data": {
                    "id": 2,
                    "name": "strings.xml",
                    "directoryId": 5,
                    "path": "/core/resources/src/main/res/values/strings.xml",
                }
            },
        ]

        matched = cap.select_app_files(files, [], config)
        self.assertEqual([f["id"] for f in matched], [2])

    def test_raises_when_no_app_files_match(self) -> None:
        files = [
            {"data": {"id": 2, "name": "home.json", "directoryId": 10, "path": "/website/home.json"}}
        ]
        directories = [{"data": {"id": 10, "name": "website", "path": "/website"}}]
        with self.assertRaises(RuntimeError):
            cap.select_app_files(files, directories, self.config)


class FetchAppProgressTests(unittest.TestCase):
    def test_fetches_app_only_progress_ignoring_website_and_website_only_languages(self) -> None:
        config = cap.CrowdinConfig(
            sources=("core/resources/src/main/res/values/strings.xml",),
            preserve_hierarchy=False,
        )

        responses = {
            f"{cap.API_BASE_URL}/projects/123/directories": {
                "data": [
                    {"data": {"id": 99, "name": "website", "directoryId": None, "path": "/website"}}
                ]
            },
            f"{cap.API_BASE_URL}/projects/123/files": {
                "data": [
                    {
                        "data": {
                            "id": 101,
                            "name": "strings.xml",
                            "directoryId": None,
                            "path": "/strings.xml",
                            "status": "active",
                        }
                    },
                    {
                        "data": {
                            "id": 202,
                            "name": "landing.json",
                            "directoryId": 99,
                            "path": "/website/landing.json",
                            "status": "active",
                        }
                    },
                ]
            },
            f"{cap.API_BASE_URL}/projects/123/languages/progress": {
                "data": [
                    {
                        "data": {
                            "languageId": "ar",
                            "language": {
                                "id": "ar",
                                "name": "Arabic",
                                "androidCode": "ar-rSA",
                                "editorCode": "ar",
                                "locale": "ar-SA",
                            },
                            "translationProgress": 52,  # polluted by website
                            "approvalProgress": 0,
                        }
                    },
                    {
                        "data": {
                            "languageId": "zh-HK",
                            "language": {
                                "id": "zh-HK",
                                "name": "Chinese Traditional, Hong Kong",
                                "androidCode": "zh-rHK",
                                "editorCode": "zhhk",
                                "locale": "zh-HK",
                            },
                            "translationProgress": 15,  # polluted by website
                            "approvalProgress": 0,
                        }
                    },
                    {
                        "data": {
                            "languageId": "ko",
                            "language": {
                                "id": "ko",
                                "name": "Korean",
                                "androidCode": "ko-rKR",
                                "editorCode": "ko",
                                "locale": "ko-KR",
                            },
                            "translationProgress": 40,
                            "approvalProgress": 0,
                        }
                    },
                ]
            },
            f"{cap.API_BASE_URL}/projects/123/files/101/languages/progress": {
                "data": [
                    {
                        "data": {
                            "languageId": "ar",
                            "translationProgress": 100,
                            "approvalProgress": 25,
                        }
                    },
                    {
                        "data": {
                            "languageId": "zh-HK",
                            "translationProgress": 0,
                            "approvalProgress": 0,
                        }
                    },
                    # 'ko' omitted here (e.g. website-only language)
                ]
            },
        }

        def fake_fetcher(url: str, headers: dict[str, str], params: dict | None) -> dict:
            self.assertEqual(headers["Authorization"], "Bearer secret-token")
            return responses[url]

        entries = cap.fetch_app_progress(
            token="secret-token",
            project_id="123",
            config=config,
            fetcher=fake_fetcher,
        )

        self.assertEqual(
            entries,
            [
                {
                    "languageId": "ar",
                    "languageName": "Arabic",
                    "androidCode": "ar-rSA",
                    "editorCode": "ar",
                    "locale": "ar-SA",
                    "translationProgress": 100,
                    "approvalProgress": 25,
                },
                {
                    "languageId": "zh-HK",
                    "languageName": "Chinese Traditional, Hong Kong",
                    "androidCode": "zh-rHK",
                    "editorCode": "zhhk",
                    "locale": "zh-HK",
                    "translationProgress": 0,
                    "approvalProgress": 0,
                },
            ],
        )

    def test_aggregates_multiple_app_files_using_word_counts_with_floor(self) -> None:
        config = cap.CrowdinConfig(
            sources=(
                "core/resources/src/main/res/values/strings.xml",
                "core/resources/src/main/res/values/plurals.xml",
            ),
            preserve_hierarchy=False,
        )

        responses = {
            f"{cap.API_BASE_URL}/projects/123/directories": {"data": []},
            f"{cap.API_BASE_URL}/projects/123/files": {
                "data": [
                    {"data": {"id": 1, "name": "strings.xml", "path": "/strings.xml"}},
                    {"data": {"id": 2, "name": "plurals.xml", "path": "/plurals.xml"}},
                ]
            },
            f"{cap.API_BASE_URL}/projects/123/languages/progress": {
                "data": [
                    {
                        "data": {
                            "languageId": "hi",
                            "language": {
                                "id": "hi",
                                "name": "Hindi",
                                "androidCode": "hi-rIN",
                                "editorCode": "hi",
                                "locale": "hi-IN",
                            },
                        }
                    }
                ]
            },
            f"{cap.API_BASE_URL}/projects/123/files/1/languages/progress": {
                "data": [
                    {
                        "data": {
                            "languageId": "hi",
                            "words": {"total": 100, "translated": 99, "approved": 50},
                            "phrases": {"total": 10, "translated": 9, "approved": 5},
                        }
                    }
                ]
            },
            f"{cap.API_BASE_URL}/projects/123/files/2/languages/progress": {
                "data": [
                    {
                        "data": {
                            "languageId": "hi",
                            "words": {"total": 900, "translated": 900, "approved": 450},
                            "phrases": {"total": 20, "translated": 20, "approved": 10},
                        }
                    }
                ]
            },
        }

        entries = cap.fetch_app_progress(
            token="tok",
            project_id="123",
            config=config,
            fetcher=lambda url, _h, _p: responses[url],
        )

        # 999 / 1000 = 99.9% -> floor = 99% (never rounds up to 100%)
        self.assertEqual(entries[0]["translationProgress"], 99)
        self.assertEqual(entries[0]["approvalProgress"], 50)

    def test_paginate_collects_multiple_pages(self) -> None:
        calls: list[int] = []

        def fake_fetcher(_url: str, _headers: dict, params: dict | None) -> dict:
            offset = (params or {})["offset"]
            calls.append(offset)
            if offset == 0:
                return {"data": [{"n": 1}, {"n": 2}]}
            return {"data": [{"n": 3}]}

        items = cap.paginate(fake_fetcher, "https://example.test", {}, limit=2)
        self.assertEqual(calls, [0, 2])
        self.assertEqual(items, [{"n": 1}, {"n": 2}, {"n": 3}])


class GenerateCrowdinSvgTests(unittest.TestCase):
    def test_renders_svgs_matching_existing_docs_from_committed_json(self) -> None:
        json_path = REPO_ROOT / "app/src/main/assets/crowdin/translation_progress.json"
        entries = gcs.load_progress_from_file(json_path)

        with tempfile.TemporaryDirectory() as tmp:
            out_dir = Path(tmp)
            gcs.generate_svgs(entries, out_dir)

            for theme in ("light", "dark"):
                expected = (REPO_ROOT / f"docs/translations-{theme}.svg").read_text(encoding="utf-8")
                actual = (out_dir / f"translations-{theme}.svg").read_text(encoding="utf-8")
                self.assertEqual(
                    actual.replace("\r\n", "\n"),
                    expected.replace("\r\n", "\n"),
                )

    def test_standalone_mode_uses_app_only_fetcher(self) -> None:
        fake_entries = [
            {
                "languageId": "de",
                "languageName": "German",
                "androidCode": "de-rDE",
                "editorCode": "de",
                "locale": "de-DE",
                "translationProgress": 100,
                "approvalProgress": 0,
            }
        ]
        with tempfile.TemporaryDirectory() as tmp:
            out_dir = Path(tmp)
            with (
                patch.dict("os.environ", {"CROWDIN_PERSONAL_TOKEN": "t", "CROWDIN_PROJECT_ID": "p"}),
                patch.object(gcs, "parse_crowdin_config", return_value=cap.CrowdinConfig(("strings.xml",))),
                patch.object(gcs, "fetch_app_progress", return_value=fake_entries) as mock_fetch,
            ):
                exit_code = gcs.main(["--output-dir", str(out_dir)])

            self.assertEqual(exit_code, 0)
            mock_fetch.assert_called_once()
            svg_text = (out_dir / "translations-light.svg").read_text(encoding="utf-8")
            self.assertIn("German", svg_text)
            self.assertIn("100%", svg_text)

    def test_escapes_cdata_terminator_in_language_name(self) -> None:
        svg = gcs.render_svg(
            [{"languageName": "Test]]>Lang", "translationProgress": 50}],
            gcs.THEMES["light"],
        )
        self.assertIn("<![CDATA[Test]]]]><![CDATA[>Lang]]>", svg)


if __name__ == "__main__":
    unittest.main()
