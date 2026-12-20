"""Offline free Tesseract OCR engine tailored for manga & manhwa pages.

Runs directly on GitHub Actions' Ubuntu runner — zero API keys, zero Gemini cost!
Groups individual OCR words into speech-bubble blocks cleanly in reading order.
"""

from __future__ import annotations

import logging
import re
from dataclasses import dataclass
from pathlib import Path
from typing import Any, Dict, List, Tuple

from config import BotConfig

logger = logging.getLogger(__name__)

# Filter pure punctuation/art-line noise like "|", "_", ".", "`"
ALNUM_PATTERN = re.compile(r"[A-Za-z0-9]")


@dataclass
class OcrWordBox:
    text: str
    left: int
    top: int
    right: int
    bottom: int
    conf: float
    block_num: int
    par_num: int
    line_num: int


@dataclass
class BubbleBlock:
    left: int
    top: int
    right: int
    bottom: int
    lines: List[Tuple[int, int, str]]  # (top, left, line_text)

    @property
    def height(self) -> int:
        return max(1, self.bottom - self.top)

    @property
    def text(self) -> str:
        ordered = sorted(self.lines, key=lambda item: (item[0], item[1]))
        joined = " ".join(t for _, _, t in ordered)
        # Re-join simple line-break hyphenations like "UN- STOPPABLE"
        joined = re.sub(r"([A-Za-z])-\s+([A-Za-z])", r"\1\2", joined)
        joined = re.sub(r"\s+", " ", joined).strip()
        return joined

    def merge_word(self, word: OcrWordBox, line_top: int, line_left: int, line_text: str) -> None:
        self.left = min(self.left, word.left)
        self.top = min(self.top, word.top)
        self.right = max(self.right, word.right)
        self.bottom = max(self.bottom, word.bottom)
        self.lines.append((line_top, line_left, line_text))


def _guess_item_type(text: str) -> str:
    """Best-effort label ('dialogue', 'sfx', 'narration') — user can adjust in any AI."""
    compact = re.sub(r"[^A-Za-z0-9 ]+", "", text).strip()
    words = compact.split()
    if len(words) == 1 and len(compact) <= 9 and compact.isupper():
        if any(tag in compact for tag in ("BOOM", "CRASH", "SLAM", "WHOOSH", "THUD", "SNAP", "CLACK", "BANG", "POW", "ZAP", "ROAR", "CRACK", "SHHH", "SFX")):
            return "sfx"
    return "dialogue"


def _clean_word(raw: str) -> str:
    text = raw.strip()
    if not text or not ALNUM_PATTERN.search(text):
        return ""
    # Strip stray OCR edge pipes/backticks
    text = text.strip("|`~_^")
    return text if ALNUM_PATTERN.search(text) else ""


def group_tesseract_words_into_bubbles(
    words: List[OcrWordBox],
    image_height: int,
    image_width: int,
) -> List[Dict[str, str]]:
    """Group Tesseract line boxes belonging to the same speech bubble cleanly.

    Pure Python helper — also unit-tested without requiring Tesseract binary locally.
    """
    if not words:
        return []

    # 1. Build line boxes using Tesseract's (block_num, par_num, line_num)
    lines_map: Dict[Tuple[int, int, int], List[OcrWordBox]] = {}
    for w in words:
        key = (w.block_num, w.par_num, w.line_num)
        lines_map.setdefault(key, []).append(w)

    line_boxes: List[Dict[str, Any]] = []
    for line_words in lines_map.values():
        line_words.sort(key=lambda w: w.left)
        cleaned_tokens = [_clean_word(w.text) for w in line_words]
        cleaned_tokens = [t for t in cleaned_tokens if t]
        if not cleaned_tokens:
            continue
        text = " ".join(cleaned_tokens)
        # Drop single stray punctuation/1-letter artifact unless meaningful (I / A)
        if len(text) == 1 and text.upper() not in {"I", "A"}:
            continue
        left = min(w.left for w in line_words)
        top = min(w.top for w in line_words)
        right = max(w.right for w in line_words)
        bottom = max(w.bottom for w in line_words)
        avg_h = sum(max(1, w.bottom - w.top) for w in line_words) / len(line_words)
        line_boxes.append(
            {
                "text": text,
                "left": left,
                "top": top,
                "right": right,
                "bottom": bottom,
                "h": avg_h,
            }
        )

    if not line_boxes:
        return []

    # 2. Sort top-to-bottom, then left-to-right, and cluster nearby lines into one bubble
    line_boxes.sort(key=lambda b: (b["top"], b["left"]))
    bubbles: List[Dict[str, Any]] = []
    for lb in line_boxes:
        matched = None
        for b in bubbles:
            v_gap = lb["top"] - b["bottom"]
            h_overlap = min(lb["right"], b["right"]) - max(lb["left"], b["left"])
            max_w = max(lb["right"] - lb["left"], b["right"] - b["left"], 1)
            line_h = max(lb["h"], b["avg_h"], 10.0)
            center_dx = abs(((lb["left"] + lb["right"]) / 2.0) - ((b["left"] + b["right"]) / 2.0))

            # Lines inside one comic bubble are vertically close & horizontally aligned
            vertically_close = -line_h * 0.6 <= v_gap <= line_h * 1.45
            horizontally_close = (h_overlap >= -line_h * 0.8) or (center_dx <= max_w * 0.55)
            if vertically_close and horizontally_close:
                matched = b
                break

        if matched is None:
            bubbles.append(
                {
                    "left": lb["left"],
                    "top": lb["top"],
                    "right": lb["right"],
                    "bottom": lb["bottom"],
                    "avg_h": lb["h"],
                    "lines": [lb],
                }
            )
        else:
            matched["left"] = min(matched["left"], lb["left"])
            matched["top"] = min(matched["top"], lb["top"])
            matched["right"] = max(matched["right"], lb["right"])
            matched["bottom"] = max(matched["bottom"], lb["bottom"])
            matched["lines"].append(lb)

    # 3. Sort bubbles top-to-bottom (row-bucketed cleanly)
    row_bucket = max(40, int(image_height * 0.04)) if image_height > 0 else 60
    bubbles.sort(key=lambda b: (b["top"] // row_bucket, b["left"]))

    results: List[Dict[str, str]] = []
    for bubble in bubbles:
        ordered_lines = sorted(bubble["lines"], key=lambda l: (l["top"], l["left"]))
        text = " ".join(l["text"] for l in ordered_lines)
        text = re.sub(r"([A-Za-z])-\s+([A-Za-z])", r"\1\2", text)
        text = re.sub(r"\s+", " ", text).strip()
        if not text:
            continue
        results.append({"type": _guess_item_type(text), "text": text})
    return results


def _preprocess_tile(img: Any) -> Any:
    """Enhance black/white contrast for crisp manga bubble text recognition."""
    from PIL import ImageEnhance, ImageOps

    gray = ImageOps.grayscale(img)
    boosted = ImageOps.autocontrast(gray, cutoff=1)
    sharpened = ImageEnhance.Sharpness(boosted).enhance(1.5)
    return sharpened


def ocr_image_file(image_path: Path, config: BotConfig) -> List[Dict[str, str]]:
    """Run offline Tesseract OCR on one manga/manhwa page (auto-tiling tall webtoon strips)."""
    import pytesseract
    from PIL import Image, ImageOps

    with Image.open(image_path) as raw_img:
        img = ImageOps.exif_transpose(raw_img)
        if img.mode in ("RGBA", "LA") or (img.mode == "P" and "transparency" in img.info):
            bg = Image.new("RGB", img.size, (255, 255, 255))
            rgba = img.convert("RGBA")
            bg.paste(rgba, mask=rgba.split()[-1])
            img = bg
        elif img.mode != "RGB":
            img = img.convert("RGB")

        width, height = img.size
        # Upscale small scans or gently cap giant pages for crisp OCR & safe RAM
        if width < 1000 or width > config.ocr_target_width:
            scale = config.ocr_target_width / float(width)
            new_h = max(1, int(round(height * scale)))
            img = img.resize((config.ocr_target_width, new_h), Image.Resampling.LANCZOS)
            width, height = img.size

        tile_boxes: List[Tuple[int, int]] = []
        if height <= config.tile_max_height:
            tile_boxes.append((0, height))
        else:
            step = max(500, config.tile_max_height - config.tile_overlap_px)
            top = 0
            while top < height:
                bottom = min(height, top + config.tile_max_height)
                tile_boxes.append((top, bottom))
                if bottom >= height:
                    break
                top += step

        tess_config = f"--oem 3 --psm {config.ocr_psm}"
        page_items: List[Dict[str, str]] = []
        for top, bottom in tile_boxes:
            crop = img if len(tile_boxes) == 1 else img.crop((0, top, width, bottom))
            prepped = _preprocess_tile(crop)
            data = pytesseract.image_to_data(
                prepped,
                lang=config.ocr_lang,
                config=tess_config,
                output_type=pytesseract.Output.DICT,
            )
            words: List[OcrWordBox] = []
            count = len(data.get("text", []))
            for idx in range(count):
                raw_txt = str(data["text"][idx] or "").strip()
                if not raw_txt:
                    continue
                try:
                    conf = float(data["conf"][idx])
                except (ValueError, TypeError):
                    conf = -1.0
                if conf < config.ocr_min_confidence:
                    continue
                words.append(
                    OcrWordBox(
                        text=raw_txt,
                        left=int(data["left"][idx]),
                        top=int(data["top"][idx]),
                        right=int(data["left"][idx]) + int(data["width"][idx]),
                        bottom=int(data["top"][idx]) + int(data["height"][idx]),
                        conf=conf,
                        block_num=int(data["block_num"][idx]),
                        par_num=int(data["par_num"][idx]),
                        line_num=int(data["line_num"][idx]),
                    )
                )
            page_items.extend(group_tesseract_words_into_bubbles(words, crop.height, crop.width))

        return page_items
