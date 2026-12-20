"""Strict JSON schema validation and Hinglish dubbing rule linter."""

from __future__ import annotations

import json
import re
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any, Dict, List, Set, Tuple

ALLOWED_ITEM_TYPES: Set[str] = {"dialogue", "narration", "sign", "sfx"}

# Forbidden disrespectful pronouns — must use TUM / TUMHE / TUMHARE instead.
FORBIDDEN_PRONOUN_PATTERN = re.compile(
    r"\b(TU|TUJHE|TUJHSE|TUJHKO|TUJHPE|TUJHME|TERE|TERA|TERI)\b"
)

# Reject non-Roman scripts (Devanagari, Japanese Hiragana/Katakana, CJK, Korean Hangul).
NON_ROMAN_SCRIPT_PATTERN = re.compile(
    r"[\u0900-\u097F\u3040-\u30FF\u4E00-\u9FFF\uAC00-\uD7AF\u1100-\u11FF\u3130-\u318F]"
)

# High-precision English stopwords used to detect untranslated English sentences.
ENGLISH_STOPWORDS: Set[str] = {
    "THE", "YOU", "YOUR", "YOURS", "YOU'RE", "ARE", "WERE", "WAS", "HAVE", "HAS",
    "HAD", "WILL", "WOULD", "COULD", "SHOULD", "SHALL", "WHAT", "WHY", "WHERE",
    "WHEN", "WHO", "WHOM", "WHICH", "THIS", "THAT", "THESE", "THOSE", "THEY",
    "THEIR", "THEM", "THERE", "HERE", "WITH", "FROM", "ABOUT", "INTO", "OVER",
    "UNDER", "BECAUSE", "BEFORE", "AFTER", "GOING", "WANT", "WANTED", "KNOW",
    "KNEW", "THINK", "THOUGHT", "NEVER", "ALWAYS", "DON'T", "DIDN'T", "DOESN'T",
    "WON'T", "CAN'T", "COULDN'T", "WOULDN'T", "ISN'T", "AREN'T", "I'M", "I'VE",
    "I'LL", "WE'RE", "WE'LL", "THEY'RE", "IT'S", "THAT'S", "JUST", "VERY", "ONLY",
    "SOME", "MUCH", "MORE", "MOST", "ALSO", "HOW", "BEEN", "DOING", "BEING",
    "COME", "CAME", "TAKE", "TOOK", "MAKE", "MADE", "SAID", "TELL", "TOLD",
    "HEAR", "HEARD", "LOOK", "EVEN", "STILL", "AGAIN", "STUPID", "NEED", "DOES",
    "FOR", "NOT", "BUT", "AND", "SHE", "HIS", "HER", "OUR", "ITS", "CAN", "MAY",
}

# Common Roman Hindi markers — if present, bubble is already in Hinglish.
HINDI_MARKERS: Set[str] = {
    "HAI", "HAIN", "HO", "HUN", "THA", "THI", "THE", "NAHI", "NAH", "NA", "MAT",
    "KYA", "KYUN", "KYU", "KAUN", "KAHAN", "KAHA", "KAB", "KAISE", "KAISA",
    "KAISI", "KITNA", "KITNE", "MAIN", "MEIN", "MERA", "MERI", "MERE", "MUJHE",
    "MUJHSE", "HUM", "HAMARA", "HAMARE", "HAMARI", "HUME", "TUM", "TUMHE",
    "TUMHARE", "TUMHARA", "TUMHARI", "TUMSE", "AAP", "APNA", "APNE", "APNI",
    "YEH", "YE", "WOH", "WO", "USKA", "USKE", "USKI", "UNKA", "UNKE", "UNKI",
    "ISKA", "ISKE", "ISKI", "KO", "KA", "KI", "KE", "SE", "PAR", "PE", "TAK",
    "TOH", "BHI", "HI", "AB", "ABHI", "PHIR", "YAHA", "WAHA", "WAHIN", "YAHIN",
    "KAR", "KARO", "KARNA", "KARTE", "KARTA", "KARTI", "KIYA", "HOGA", "HOGI",
    "HONGE", "HUA", "HUI", "HUE", "RAHA", "RAHE", "RAHI", "GAYA", "GAYE", "GAYI",
    "JAO", "AAO", "CHALO", "RUKO", "SUNO", "DEKHO", "BOLO", "BATAO", "SOCHO",
    "SAKO", "SAKTA", "SAKTE", "SAKTI", "CHAHIYE", "LAGTA", "LAGTI", "PATA",
    "BAAT", "WAQT", "SHAYAD", "BILKUL", "ZARUR", "ZAROOR", "LEKIN", "MAGAR",
    "AGAR", "KYUNKI", "ISLIYE", "SIRF", "SAB", "KOI", "KUCH", "BAHUT", "ZYADA",
    "THODA", "EK", "DO", "TEEN", "YAAR", "BHAI", "ARRE", "ARE", "OHE", "OYE",
    "BAKWAS", "PAGAL", "KHATAM", "ZINDA", "MAR", "MAAR", "BACH", "BACHAO",
    "TAKAT", "HIMMAT", "DHOKA", "WAADA", "DUSHMAN", "DOST", "DUNIYA", "RAJA",
    "SACH", "JHOOT", "THEEK", "ACHA", "ACCHA", "BURA", "JALDI", "DER", "SAATH",
    "PAAS", "DOOR", "AAGE", "PEECHE", "UPAR", "NEECHE", "ANDAR", "BAHAR",
}

TOKEN_PATTERN = re.compile(r"[A-Z]+(?:'[A-Z]+)?")


@dataclass
class ValidationIssue:
    severity: str  # "error" or "warning"
    code: str
    message: str
    page_number: int | None = None
    item_id: str | None = None


@dataclass
class ValidationResult:
    issues: List[ValidationIssue] = field(default_factory=list)
    bad_item_ids: List[str] = field(default_factory=list)

    @property
    def errors(self) -> List[ValidationIssue]:
        return [i for i in self.issues if i.severity == "error"]

    @property
    def warnings(self) -> List[ValidationIssue]:
        return [i for i in self.issues if i.severity == "warning"]

    @property
    def is_valid(self) -> bool:
        return len(self.errors) == 0

    def add_error(
        self,
        code: str,
        message: str,
        page_number: int | None = None,
        item_id: str | None = None,
    ) -> None:
        self.issues.append(ValidationIssue("error", code, message, page_number, item_id))
        if item_id and item_id not in self.bad_item_ids:
            self.bad_item_ids.append(item_id)

    def add_warning(
        self,
        code: str,
        message: str,
        page_number: int | None = None,
        item_id: str | None = None,
    ) -> None:
        self.issues.append(ValidationIssue("warning", code, message, page_number, item_id))

    def summary(self, max_items: int = 8) -> str:
        lines = [
            f"Valid: {self.is_valid} | Errors: {len(self.errors)} | Warnings: {len(self.warnings)}"
        ]
        for issue in self.issues[:max_items]:
            loc = f" [{issue.item_id}]" if issue.item_id else ""
            lines.append(f"- {issue.severity.upper()} ({issue.code}){loc}: {issue.message}")
        if len(self.issues) > max_items:
            lines.append(f"... and {len(self.issues) - max_items} more issue(s).")
        return "\n".join(lines)


def _validate_base_structure(data: Any, result: ValidationResult) -> List[Dict[str, Any]]:
    if not isinstance(data, dict):
        result.add_error("ROOT_TYPE", "Root JSON must be an object.")
        return []

    for key in ("chapter_id", "total_pages", "pages"):
        if key not in data:
            result.add_error("MISSING_KEY", f"Missing required root key: '{key}'.")

    if not isinstance(data.get("chapter_id"), str) or not data.get("chapter_id", "").strip():
        result.add_error("INVALID_CHAPTER_ID", "'chapter_id' must be a non-empty string.")

    pages = data.get("pages")
    if not isinstance(pages, list):
        result.add_error("INVALID_PAGES", "'pages' must be a JSON array.")
        return []

    total_pages = data.get("total_pages")
    if not isinstance(total_pages, int) or isinstance(total_pages, bool) or total_pages < 0:
        result.add_error("INVALID_TOTAL_PAGES", "'total_pages' must be a non-negative integer.")
    elif total_pages != len(pages):
        result.add_error(
            "PAGE_COUNT_MISMATCH",
            f"'total_pages' ({total_pages}) does not match len(pages) ({len(pages)}).",
        )

    seen_pages: Set[int] = set()
    seen_ids: Set[str] = set()
    prev_page_num = 0

    for idx, page in enumerate(pages):
        if not isinstance(page, dict):
            result.add_error("INVALID_PAGE_ENTRY", f"pages[{idx}] must be an object.")
            continue

        page_num = page.get("page_number")
        if not isinstance(page_num, int) or isinstance(page_num, bool) or page_num < 1:
            result.add_error("INVALID_PAGE_NUMBER", f"pages[{idx}].page_number must be >= 1.")
            continue

        if page_num in seen_pages:
            result.add_error(
                "DUPLICATE_PAGE", f"Duplicate page_number {page_num}.", page_number=page_num
            )
        if page_num < prev_page_num:
            result.add_error(
                "PAGE_ORDER",
                f"Page {page_num} is out of ascending order (after {prev_page_num}).",
                page_number=page_num,
            )
        seen_pages.add(page_num)
        prev_page_num = page_num

        if not isinstance(page.get("image_file"), str) or not page.get("image_file", "").strip():
            result.add_error(
                "MISSING_IMAGE_FILE",
                f"Page {page_num} missing non-empty 'image_file'.",
                page_number=page_num,
            )

        items = page.get("items")
        if not isinstance(items, list):
            result.add_error(
                "INVALID_ITEMS",
                f"Page {page_num} 'items' must be an array.",
                page_number=page_num,
            )
            continue

        prev_order = -1
        for item_idx, item in enumerate(items):
            if not isinstance(item, dict):
                result.add_error(
                    "INVALID_ITEM",
                    f"Page {page_num} items[{item_idx}] must be an object.",
                    page_number=page_num,
                )
                continue

            item_id = item.get("id")
            if not isinstance(item_id, str) or not item_id.strip():
                result.add_error(
                    "INVALID_ITEM_ID",
                    f"Page {page_num} items[{item_idx}] missing valid 'id'.",
                    page_number=page_num,
                )
                continue

            if item_id in seen_ids:
                result.add_error(
                    "DUPLICATE_ITEM_ID",
                    f"Duplicate text id '{item_id}'.",
                    page_number=page_num,
                    item_id=item_id,
                )
            seen_ids.add(item_id)

            item_type = item.get("type")
            if item_type not in ALLOWED_ITEM_TYPES:
                result.add_error(
                    "INVALID_ITEM_TYPE",
                    f"Invalid type '{item_type}'. Allowed: {sorted(ALLOWED_ITEM_TYPES)}.",
                    page_number=page_num,
                    item_id=item_id,
                )

            order = item.get("reading_order")
            if not isinstance(order, int) or isinstance(order, bool) or order < 1:
                result.add_error(
                    "INVALID_READING_ORDER",
                    f"'reading_order' must be an integer >= 1.",
                    page_number=page_num,
                    item_id=item_id,
                )
            elif order < prev_order:
                result.add_warning(
                    "READING_ORDER_NON_ASC",
                    f"reading_order {order} is smaller than previous {prev_order}.",
                    page_number=page_num,
                    item_id=item_id,
                )
            else:
                prev_order = order

            text = item.get("text")
            if not isinstance(text, str) or not text.strip():
                result.add_error(
                    "EMPTY_TEXT",
                    "Item 'text' must be a non-empty string.",
                    page_number=page_num,
                    item_id=item_id,
                )

    return pages


def validate_ocr_json(data: Any) -> ValidationResult:
    """Validate structured OCR JSON before sending it to Gemini translation."""
    result = ValidationResult()
    _validate_base_structure(data, result)
    return result


def check_hinglish_text(
    text: str,
    item_type: str,
    source_english: str | None = None,
) -> List[Tuple[str, str, str]]:
    """Return list of (severity, code, message) rule violations for one bubble."""
    findings: List[Tuple[str, str, str]] = []

    if not text or not text.strip():
        return [("error", "EMPTY_TEXT", "Translated text is empty.")]

    if any(ch.islower() for ch in text):
        findings.append(("error", "NOT_UPPERCASE", "Output must be strictly UPPERCASE."))

    if NON_ROMAN_SCRIPT_PATTERN.search(text):
        findings.append(
            ("error", "NON_ROMAN_SCRIPT", "Use Roman Hindi only (no Devanagari/CJK/Hangul).")
        )

    upper = text.upper()
    forbidden_match = FORBIDDEN_PRONOUN_PATTERN.search(upper)
    if forbidden_match:
        findings.append(
            (
                "error",
                "FORBIDDEN_PRONOUN",
                f"Forbidden pronoun '{forbidden_match.group(1)}'. Use TUM/TUMHE/TUMHARE.",
            )
        )

    # Check if dialogue/narration looks left completely in English.
    if item_type in {"dialogue", "narration"}:
        tokens = TOKEN_PATTERN.findall(upper)
        if len(tokens) >= 4:
            stopword_hits = sum(1 for t in tokens if t in ENGLISH_STOPWORDS)
            hindi_hits = sum(1 for t in tokens if t in HINDI_MARKERS)
            if hindi_hits == 0 and stopword_hits >= 2:
                findings.append(
                    (
                        "error",
                        "LIKELY_UNTRANSLATED_ENGLISH",
                        "Dialogue appears untranslated in English. Translate to Roman Hinglish.",
                    )
                )

        if source_english is not None:
            norm_src = re.sub(r"[^A-Z0-9]+", "", source_english.upper())
            norm_dst = re.sub(r"[^A-Z0-9]+", "", upper)
            src_tokens = TOKEN_PATTERN.findall(source_english.upper())
            if (
                norm_src
                and norm_src == norm_dst
                and len(src_tokens) >= 3
                and not any(t in HINDI_MARKERS for t in src_tokens)
            ):
                findings.append(
                    (
                        "error",
                        "IDENTICAL_TO_ENGLISH",
                        "Line matches source English identically without Hinglish translation.",
                    )
                )

    return findings


def validate_translated_json(
    translated_data: Any,
    ocr_data: Any | None = None,
    strict_hinglish: bool = True,
) -> ValidationResult:
    """Validate final translated.json schema, parity against OCR JSON, and Hinglish rules."""
    result = ValidationResult()
    t_pages = _validate_base_structure(translated_data, result)

    # Build lookup from OCR JSON for strict parity checks.
    ocr_item_text_map: Dict[str, str] = {}
    if ocr_data is not None:
        o_pages = ocr_data.get("pages", []) if isinstance(ocr_data, dict) else []
        if isinstance(translated_data, dict) and ocr_data.get("chapter_id") != translated_data.get("chapter_id"):
            result.add_error("CHAPTER_ID_MISMATCH", "chapter_id does not match OCR JSON.")
        if len(o_pages) != len(t_pages):
            result.add_error(
                "PAGE_LIST_MISMATCH",
                f"Page count ({len(t_pages)}) != OCR page count ({len(o_pages)}).",
            )
        else:
            for o_page, t_page in zip(o_pages, t_pages):
                if not isinstance(o_page, dict) or not isinstance(t_page, dict):
                    continue
                pnum = o_page.get("page_number")
                if pnum != t_page.get("page_number"):
                    result.add_error(
                        "PAGE_NUMBER_MISMATCH",
                        f"Expected page {pnum}, got {t_page.get('page_number')}.",
                        page_number=pnum,
                    )
                    continue
                if o_page.get("image_file") != t_page.get("image_file"):
                    result.add_error(
                        "IMAGE_FILE_MISMATCH",
                        f"Page {pnum} image_file does not match OCR JSON.",
                        page_number=pnum,
                    )

                o_items = o_page.get("items", [])
                t_items = t_page.get("items", [])
                if len(o_items) != len(t_items):
                    result.add_error(
                        "ITEM_COUNT_MISMATCH",
                        f"Page {pnum} has {len(t_items)} items, expected {len(o_items)}.",
                        page_number=pnum,
                    )
                    continue
                for o_item, t_item in zip(o_items, t_items):
                    oid = o_item.get("id")
                    tid = t_item.get("id")
                    if oid != tid:
                        result.add_error(
                            "ITEM_ID_ORDER_MISMATCH",
                            f"Page {pnum} expected id '{oid}' in original order, got '{tid}'.",
                            page_number=pnum,
                            item_id=str(tid),
                        )
                    if o_item.get("type") != t_item.get("type"):
                        result.add_error(
                            "ITEM_TYPE_MISMATCH",
                            f"Type changed for '{oid}': '{o_item.get('type')}' -> '{t_item.get('type')}'.",
                            page_number=pnum,
                            item_id=str(oid),
                        )
                    if o_item.get("reading_order") != t_item.get("reading_order"):
                        result.add_error(
                            "READING_ORDER_MISMATCH",
                            f"reading_order changed for '{oid}'.",
                            page_number=pnum,
                            item_id=str(oid),
                        )
                    if isinstance(oid, str) and isinstance(o_item.get("text"), str):
                        ocr_item_text_map[oid] = o_item["text"]

    # Check Hinglish dubbing rules on every bubble.
    if strict_hinglish:
        for page in t_pages:
            if not isinstance(page, dict):
                continue
            pnum = page.get("page_number")
            for item in page.get("items", []):
                if not isinstance(item, dict):
                    continue
                item_id = item.get("id")
                item_type = str(item.get("type", "dialogue"))
                text = item.get("text")
                if not isinstance(text, str):
                    continue
                src_text = ocr_item_text_map.get(str(item_id))
                for severity, code, message in check_hinglish_text(text, item_type, src_text):
                    if severity == "error":
                        result.add_error(code, message, page_number=pnum, item_id=str(item_id))
                    else:
                        result.add_warning(code, message, page_number=pnum, item_id=str(item_id))

    return result


def load_json_file(path: Path) -> Any:
    with path.open("r", encoding="utf-8") as fh:
        return json.load(fh)


def _extract_translation_lookup(user_data: Any) -> Dict[str, str]:
    """Accept multiple friendly JSON formats produced by external AI tools.

    Supports:
    - Full schema: {"pages": [{"items": [{"id": "p001_001", "text": "..."}]}]}
    - Flat items list: {"items": [{"id": "p001_001", "text": "..."}]}
    - Simple ID map: {"p001_001": "...", "p001_002": "..."}
    - Direct JSON array: [{"id": "p001_001", "text": "..."}]
    """
    lookup: Dict[str, str] = {}

    if isinstance(user_data, list):
        for entry in user_data:
            if isinstance(entry, dict) and entry.get("id") and isinstance(entry.get("text"), str):
                lookup[str(entry["id"]).strip()] = entry["text"].strip()
        return lookup

    if not isinstance(user_data, dict):
        return lookup

    if isinstance(user_data.get("pages"), list):
        for page in user_data["pages"]:
            if not isinstance(page, dict):
                continue
            for item in page.get("items", []):
                if isinstance(item, dict) and item.get("id") and isinstance(item.get("text"), str):
                    lookup[str(item["id"]).strip()] = item["text"].strip()
        return lookup

    if isinstance(user_data.get("items"), list):
        for item in user_data["items"]:
            if isinstance(item, dict) and item.get("id") and isinstance(item.get("text"), str):
                lookup[str(item["id"]).strip()] = item["text"].strip()
        return lookup

    # Flat {"p001_001": "HINGLISH TEXT"} map
    for key, value in user_data.items():
        if isinstance(key, str) and isinstance(value, str) and value.strip():
            if re.match(r"^p\d+_\d+$", key.strip()):
                lookup[key.strip()] = value.strip()

    return lookup


def merge_english_with_hinglish(
    ocr_data: Dict[str, Any],
    user_translated_data: Any,
    auto_uppercase: bool = True,
) -> Tuple[Dict[str, Any], ValidationResult, int, int]:
    """Replace ONLY English 'text' values in ocr.json using user-supplied Hinglish JSON.

    Strictly preserves chapter_id, page numbers, image_file, text IDs, types,
    reading_order, and original order even if an external AI altered metadata.

    Returns: (merged_doc, validation_result, replaced_count, missing_count)
    """
    lookup = _extract_translation_lookup(user_translated_data)
    replaced = 0
    missing = 0
    new_pages: List[Dict[str, Any]] = []

    for page in ocr_data.get("pages", []):
        new_items: List[Dict[str, Any]] = []
        for item in page.get("items", []):
            item_id = str(item["id"])
            raw_new_text = lookup.get(item_id, "")
            if raw_new_text:
                final_text = raw_new_text.upper() if auto_uppercase else raw_new_text
                replaced += 1
            else:
                final_text = str(item["text"])
                missing += 1
            new_items.append(
                {
                    "id": item_id,
                    "type": item["type"],
                    "text": final_text,
                    "reading_order": item["reading_order"],
                }
            )
        new_pages.append(
            {
                "page_number": page["page_number"],
                "image_file": page["image_file"],
                "items": new_items,
            }
        )

    merged_doc: Dict[str, Any] = {
        "chapter_id": ocr_data["chapter_id"],
        "source_zip": ocr_data.get("source_zip", ""),
        "language": "HINGLISH_UPPERCASE_ANIME_DUB",
        "total_pages": len(new_pages),
        "pages": new_pages,
    }

    result = validate_translated_json(merged_doc, ocr_data, strict_hinglish=True)
    if missing > 0:
        result.add_error(
            "MISSING_TRANSLATION_IDS",
            f"{missing} bubble ID(s) were missing in your uploaded JSON and kept original English.",
        )
    return merged_doc, result, replaced, missing

