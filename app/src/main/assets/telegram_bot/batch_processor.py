"""Safe ZIP extraction and batched offline Tesseract OCR with checkpoint resume."""

from __future__ import annotations

import hashlib
import logging
import re
import time
import zipfile
from dataclasses import dataclass
from pathlib import Path
from typing import Any, Dict, List, Optional, Tuple

from config import BotConfig
from json_validator import ValidationResult, validate_ocr_json
from ocr_engine import ocr_image_file
from state_store import StateStore

logger = logging.getLogger(__name__)

IMAGE_EXTENSIONS = {".png", ".jpg", ".jpeg", ".webp", ".bmp"}


class ChapterProcessingError(RuntimeError):
    """User-facing error raised when a chapter ZIP cannot be processed safely."""


@dataclass
class OcrRunOutcome:
    status: str  # "ocr_done" or "paused"
    chapter_id: str
    total_pages: int
    ocr_done_pages: int
    bubble_count: int
    ocr_path: Path
    validation: Optional[ValidationResult] = None
    message: str = ""


def natural_sort_key(text: str) -> List[Any]:
    """Sort '1.png, 2.png, 10.png' in true numeric order."""
    return [
        int(token) if token.isdigit() else token.lower()
        for token in re.split(r"(\d+)", text)
    ]


def compute_sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(65536), b""):
            digest.update(chunk)
    return digest.hexdigest()


def safe_extract_images(zip_path: Path, output_dir: Path, config: BotConfig) -> List[Path]:
    """Safely extract manga/manhwa images from a ZIP archive with Zip-Slip & bomb guards."""
    output_dir.mkdir(parents=True, exist_ok=True)
    target_root = output_dir.resolve()
    extracted: List[Path] = []
    total_uncompressed = 0

    try:
        zf = zipfile.ZipFile(zip_path, "r")
    except zipfile.BadZipFile as exc:
        raise ChapterProcessingError(
            "Valid ZIP file nahi hai. Chapter pages ko dobara ZIP karke bhejo."
        ) from exc

    with zf:
        infos = sorted(
            zf.infolist(), key=lambda info: natural_sort_key(info.filename)
        )
        for info in infos:
            if info.is_dir():
                continue
            normalized_name = info.filename.replace("\\", "/")
            if (
                normalized_name.startswith("__MACOSX/")
                or "/__MACOSX/" in normalized_name
                or Path(normalized_name).name.startswith(".")
            ):
                continue

            suffix = Path(normalized_name).suffix.lower()
            if suffix not in IMAGE_EXTENSIONS:
                continue

            total_uncompressed += info.file_size
            if total_uncompressed > config.max_uncompressed_bytes:
                raise ChapterProcessingError(
                    f"Chapter unzip size limit ({config.max_uncompressed_mb} MB) se bada hai."
                )

            if len(extracted) >= config.max_pages_per_chapter:
                raise ChapterProcessingError(
                    f"Chapter me {config.max_pages_per_chapter} se zyada pages hain. "
                    "Ise 2 chhote ZIPs me split karke bhejo."
                )

            # Prevent Zip-Slip traversal
            dest_path = (target_root / normalized_name).resolve()
            if target_root not in dest_path.parents and dest_path != target_root:
                raise ChapterProcessingError(
                    "ZIP me unsafe file paths mile, isliye reject kar diya gaya."
                )

            dest_path.parent.mkdir(parents=True, exist_ok=True)
            with zf.open(info, "r") as src, dest_path.open("wb") as dst:
                while True:
                    chunk = src.read(65536)
                    if not chunk:
                        break
                    dst.write(chunk)
            extracted.append(dest_path)

    if not extracted:
        raise ChapterProcessingError(
            "ZIP me koi image nahi mili (.png, .jpg, .jpeg, .webp, .bmp)."
        )

    extracted.sort(key=lambda p: natural_sort_key(str(p.relative_to(output_dir))))
    return extracted


def _dedupe_consecutive_overlap(items: List[Dict[str, str]]) -> List[Dict[str, str]]:
    """Drop accidental duplicate lines at overlapping webtoon strip seams."""
    cleaned: List[Dict[str, str]] = []
    seen_recent: List[str] = []
    for item in items:
        norm = re.sub(r"[^a-z0-9]+", "", item["text"].lower())
        if norm and norm in seen_recent:
            continue
        cleaned.append(item)
        seen_recent.append(norm)
        if len(seen_recent) > 6:
            seen_recent.pop(0)
    return cleaned


def _count_bubbles(doc: Dict[str, Any]) -> int:
    return sum(len(page.get("items", [])) for page in doc.get("pages", []))


def run_ocr_for_chapter(
    meta: Dict[str, Any],
    extracted_images: List[Path],
    extract_root: Path,
    config: BotConfig,
    state: StateStore,
    deadline_monotonic: float,
) -> OcrRunOutcome:
    """Extract English text from all pages in batches using free local Tesseract OCR."""
    chapter_id = meta["chapter_id"]
    source_zip = meta["file_name"]
    total_pages = len(extracted_images)
    meta["total_pages"] = total_pages

    ocr_doc: Dict[str, Any] = state.load_ocr_json(chapter_id) or {
        "chapter_id": chapter_id,
        "source_zip": source_zip,
        "ocr_engine": "tesseract-offline",
        "total_pages": total_pages,
        "pages": [],
    }
    ocr_doc["total_pages"] = total_pages
    ocr_by_page: Dict[int, Dict[str, Any]] = {
        int(p["page_number"]): p for p in ocr_doc.get("pages", []) if isinstance(p, dict)
    }

    pending_pages: List[Tuple[int, Path, str]] = []
    for page_num, img_path in enumerate(extracted_images, start=1):
        if page_num not in ocr_by_page:
            rel_name = img_path.relative_to(extract_root).as_posix()
            pending_pages.append((page_num, img_path, rel_name))

    if pending_pages:
        meta["status"] = "ocr_in_progress"
        meta["ocr_done_pages"] = len(ocr_by_page)
        state.upsert_active_chapter(meta)

    for start in range(0, len(pending_pages), config.ocr_batch_size):
        if time.monotonic() >= deadline_monotonic:
            meta["status"] = "paused"
            meta["ocr_done_pages"] = len(ocr_by_page)
            state.upsert_active_chapter(meta)
            return OcrRunOutcome(
                status="paused",
                chapter_id=chapter_id,
                total_pages=total_pages,
                ocr_done_pages=len(ocr_by_page),
                bubble_count=_count_bubbles(ocr_doc),
                ocr_path=state.chapter_ocr_path(chapter_id),
                message=(
                    f"OCR paused cleanly ({len(ocr_by_page)}/{total_pages} pages saved). "
                    "Agle run me apne aap yahin se resume hoga."
                ),
            )

        batch = pending_pages[start : start + config.ocr_batch_size]
        for page_num, img_path, rel_name in batch:
            raw_items = _dedupe_consecutive_overlap(ocr_image_file(img_path, config))
            formatted_items = []
            for order_idx, item in enumerate(raw_items, start=1):
                formatted_items.append(
                    {
                        "id": f"p{page_num:03d}_{order_idx:03d}",
                        "type": item["type"],
                        "text": item["text"],
                        "reading_order": order_idx,
                    }
                )
            ocr_by_page[page_num] = {
                "page_number": page_num,
                "image_file": rel_name,
                "items": formatted_items,
            }

        ocr_doc["pages"] = [ocr_by_page[p] for p in sorted(ocr_by_page)]
        ocr_doc["total_pages"] = len(ocr_doc["pages"])
        state.save_ocr_json(chapter_id, ocr_doc)

        meta["ocr_done_pages"] = len(ocr_by_page)
        state.upsert_active_chapter(meta)
        logger.info(
            "Chapter %s Tesseract OCR progress: %d/%d pages",
            chapter_id, len(ocr_by_page), total_pages,
        )

    ocr_doc["pages"] = [ocr_by_page[p] for p in sorted(ocr_by_page)]
    ocr_doc["total_pages"] = total_pages
    state.save_ocr_json(chapter_id, ocr_doc)

    validation = validate_ocr_json(ocr_doc)
    if not validation.is_valid:
        raise ChapterProcessingError(
            "OCR JSON validation failed:\n" + validation.summary()
        )

    return OcrRunOutcome(
        status="ocr_done",
        chapter_id=chapter_id,
        total_pages=total_pages,
        ocr_done_pages=total_pages,
        bubble_count=_count_bubbles(ocr_doc),
        ocr_path=state.chapter_ocr_path(chapter_id),
        validation=validation,
    )
