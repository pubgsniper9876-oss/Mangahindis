"""Unit tests for OCR bubble grouping, English->Hinglish JSON merge, validation & security."""

from __future__ import annotations

import sys
import tempfile
import unittest
import zipfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

from batch_processor import (
    ChapterProcessingError,
    _dedupe_consecutive_overlap,
    natural_sort_key,
    safe_extract_images,
)
from config import BotConfig
from json_validator import (
    check_hinglish_text,
    merge_english_with_hinglish,
    validate_ocr_json,
    validate_translated_json,
)
from ocr_engine import OcrWordBox, group_tesseract_words_into_bubbles
from state_store import StateStore


class TestOcrBubbleGrouping(unittest.TestCase):
    def test_groups_same_bubble_lines_and_separates_distant_bubbles(self) -> None:
        words = [
            # Bubble 1 (two stacked lines)
            OcrWordBox("YOU", 100, 100, 150, 125, 92, 1, 1, 1),
            OcrWordBox("THINK", 160, 100, 230, 125, 95, 1, 1, 1),
            OcrWordBox("SO?", 130, 132, 185, 157, 90, 1, 1, 2),
            # Bubble 2 (far below)
            OcrWordBox("NO", 120, 420, 160, 445, 96, 2, 1, 1),
            OcrWordBox("WAY!", 170, 420, 240, 445, 94, 2, 1, 1),
            # Pure punctuation noise ignored
            OcrWordBox("|", 400, 200, 404, 240, 50, 3, 1, 1),
        ]
        bubbles = group_tesseract_words_into_bubbles(words, image_height=800, image_width=600)
        self.assertEqual(len(bubbles), 2)
        self.assertEqual(bubbles[0]["text"], "YOU THINK SO?")
        self.assertEqual(bubbles[1]["text"], "NO WAY!")


class TestJsonMergeAndHinglishValidation(unittest.TestCase):
    def setUp(self) -> None:
        self.ocr_sample = {
            "chapter_id": "ch001",
            "source_zip": "chapter_01.zip",
            "total_pages": 2,
            "pages": [
                {
                    "page_number": 1,
                    "image_file": "001.png",
                    "items": [
                        {
                            "id": "p001_001",
                            "type": "dialogue",
                            "text": "Do you really think you can defeat me here?",
                            "reading_order": 1,
                        },
                        {
                            "id": "p001_002",
                            "type": "sfx",
                            "text": "BOOM!",
                            "reading_order": 2,
                        },
                    ],
                },
                {
                    "page_number": 2,
                    "image_file": "002.png",
                    "items": [
                        {
                            "id": "p002_001",
                            "type": "narration",
                            "text": "The gate opened without warning.",
                            "reading_order": 1,
                        }
                    ],
                },
            ],
        }

    def test_merge_replaces_english_and_preserves_structure(self) -> None:
        self.assertTrue(validate_ocr_json(self.ocr_sample).is_valid)
        # Simulate an AI returning lowercase + simple flat map (missing metadata)
        user_ai_output = {
            "p001_001": "Kya tumhe lagta hai tum mujhe hara sakte ho?",
            "p001_002": "dhamaam!",
            "p002_001": "bina kisi warning ke gate khul gaya.",
        }
        merged, res, replaced, missing = merge_english_with_hinglish(
            self.ocr_sample, user_ai_output, auto_uppercase=True
        )
        self.assertEqual(replaced, 3)
        self.assertEqual(missing, 0)
        self.assertTrue(res.is_valid, res.summary())
        self.assertEqual(merged["chapter_id"], "ch001")
        self.assertEqual(merged["pages"][0]["page_number"], 1)
        self.assertEqual(merged["pages"][0]["image_file"], "001.png")
        self.assertEqual(
            merged["pages"][0]["items"][0]["text"],
            "KYA TUMHE LAGTA HAI TUM MUJHE HARA SAKTE HO?",
        )

    def test_merge_flags_missing_ids_and_forbidden_pronouns(self) -> None:
        user_ai_output = {
            "items": [
                {"id": "p001_001", "text": "Tu mujhe nahi hara sakta!"},
                {"id": "p001_002", "text": "BOOM!"},
                # p002_001 intentionally missing
            ]
        }
        _, res, replaced, missing = merge_english_with_hinglish(
            self.ocr_sample, user_ai_output, auto_uppercase=True
        )
        self.assertEqual(replaced, 2)
        self.assertEqual(missing, 1)
        self.assertFalse(res.is_valid)
        codes = {e.code for e in res.errors}
        self.assertIn("FORBIDDEN_PRONOUN", codes)
        self.assertIn("MISSING_TRANSLATION_IDS", codes)

    def test_rejects_devanagari(self) -> None:
        issues = check_hinglish_text("तुम यहाँ क्यों हो?", "dialogue")
        self.assertIn("NON_ROMAN_SCRIPT", {c for _, c, _ in issues})

    def test_detects_untranslated_english(self) -> None:
        issues = check_hinglish_text(
            "YOU SHOULD NEVER HAVE COME TO THIS PLACE WITH YOUR FRIENDS!",
            "dialogue",
            "You should never have come to this place with your friends!",
        )
        self.assertIn("LIKELY_UNTRANSLATED_ENGLISH", {c for _, c, _ in issues})

    def test_detects_id_order_mismatch(self) -> None:
        broken = {
            "chapter_id": "ch001",
            "source_zip": "chapter_01.zip",
            "total_pages": 2,
            "pages": [
                {
                    "page_number": 1,
                    "image_file": "001.png",
                    "items": [
                        {"id": "p001_002", "type": "sfx", "text": "BOOM!", "reading_order": 2},
                        {"id": "p001_001", "type": "dialogue", "text": "KYA TUM READY HO?", "reading_order": 1},
                    ],
                },
                self.ocr_sample["pages"][1],
            ],
        }
        res = validate_translated_json(broken, self.ocr_sample, strict_hinglish=False)
        self.assertFalse(res.is_valid)
        self.assertTrue(any(e.code == "ITEM_ID_ORDER_MISMATCH" for e in res.errors))


class TestBatchHelpersAndState(unittest.TestCase):
    def test_natural_sort(self) -> None:
        names = ["10.png", "2.png", "1.png", "20.png", "3.png"]
        self.assertEqual(sorted(names, key=natural_sort_key), ["1.png", "2.png", "3.png", "10.png", "20.png"])

    def test_overlap_dedupe(self) -> None:
        items = [
            {"type": "dialogue", "text": "WAIT A SECOND!"},
            {"type": "dialogue", "text": "Wait a second!"},
            {"type": "dialogue", "text": "STOP RIGHT THERE!"},
        ]
        self.assertEqual(len(_dedupe_consecutive_overlap(items)), 2)

    def test_zip_slip_blocked(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            tmp_path = Path(tmp)
            zpath = tmp_path / "evil.zip"
            with zipfile.ZipFile(zpath, "w") as zf:
                zf.writestr("../../outside.png", b"fake")
            cfg = BotConfig(
                telegram_bot_token="x",
                state_dir=tmp_path / "state",
                work_dir=tmp_path / "work",
            )
            with self.assertRaises(ChapterProcessingError):
                safe_extract_images(zpath, tmp_path / "out", cfg)

    def test_state_offset_dedup_and_resume(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            tmp_path = Path(tmp)
            cfg = BotConfig(
                telegram_bot_token="x",
                state_dir=tmp_path / "state",
                work_dir=tmp_path / "work",
            )
            store = StateStore(cfg)
            store.mark_update_seen(42)
            store.upsert_active_chapter(
                {
                    "chapter_id": "c1",
                    "chat_id": 123,
                    "file_name": "ch1.zip",
                    "status": "paused",
                    "total_pages": 10,
                    "ocr_done_pages": 4,
                    "translated_done_pages": 0,
                }
            )
            reloaded = StateStore(cfg)
            self.assertEqual(reloaded.next_offset, 43)
            self.assertEqual(len(reloaded.get_resumable_chapters()), 1)
            reloaded.mark_chapter_completed(
                chapter_id="c1",
                dedup_keys=["123:tg:abc", "123:sha256:def"],
                file_name="ch1.zip",
                page_count=10,
                bubble_count=55,
                chat_id=123,
            )
            self.assertTrue(reloaded.is_chapter_processed("123:tg:abc"))
            self.assertTrue(reloaded.is_chapter_processed("123:sha256:def"))
            self.assertEqual(len(reloaded.get_resumable_chapters()), 0)


if __name__ == "__main__":
    unittest.main()
