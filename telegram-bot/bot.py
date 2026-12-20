"""Telegram Manga/Manhwa OCR + Hinglish JSON Replacer Bot (NO Gemini API Key Needed!).

Simple 2-way workflow on GitHub Actions:
1. Send chapter .ZIP / .CBZ -> Bot runs free offline Tesseract OCR -> sends ocr.json + ready AI prompt.
2. Translate ocr.json in ANY AI (ChatGPT, Gemini web, Claude, etc.) -> send translated .JSON back.
3. Bot replaces ONLY English 'text' with your Hinglish 'text' (preserving page numbers, IDs & order),
   validates Hinglish rules (UPPERCASE, Roman Hindi, TUM only), and sends final translated.json!
"""

from __future__ import annotations

import json
import logging
import shutil
import sys
import time
from pathlib import Path
from typing import Any, Dict, List, Optional

from batch_processor import (
    ChapterProcessingError,
    compute_sha256,
    run_ocr_for_chapter,
    safe_extract_images,
)
from config import BotConfig, load_config
from json_validator import (
    merge_english_with_hinglish,
    validate_translated_json,
)
from state_store import StateStore, utc_now_iso
from telegram_client import TelegramAPIError, TelegramClient

logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s | %(levelname)s | %(name)s | %(message)s",
)
logger = logging.getLogger("mangadub_bot")

HINGLISH_PROMPT_TEXT = (
    "COPY-PASTE THIS PROMPT INTO ANY AI WITH YOUR ocr.json:\n\n"
    "Translate every item's \"text\" value from English to NATURAL INDIAN HINGLISH "
    "(anime Hindi dub style). Keep the EXACT same JSON structure, chapter_id, page_number, "
    "image_file, id, type, and reading_order!\n\n"
    "STRICT RULES:\n"
    "- ALL OUTPUT IN UPPERCASE.\n"
    "- ROMAN HINDI ONLY (no Devanagari).\n"
    "- SIMPLE HINDI + EVERYDAY ENGLISH.\n"
    "- SHORT, PUNCHY DIALOGUES.\n"
    "- ALWAYS USE: TUM, TUMHE, TUMHARE.\n"
    "- NEVER USE: TU, TUJHE, TERE, TERA, TERI.\n"
    "- PRESERVE CHARACTER NAMES & LORE.\n"
    "- KEEP EACH BUBBLE SEPARATE.\n"
    "- DO NOT LEAVE ENGLISH DIALOGUE UNTRANSLATED.\n"
    "- Return ONLY valid JSON (no explanation)."
)


def format_start_message(config: BotConfig) -> str:
    return (
        "NAMASTE! NO-API-KEY MANGA OCR & HINGLISH JSON BOT READY HAI.\n\n"
        "SIMPLE 2-STEP USE:\n"
        "1. Chapter .ZIP bhejo (max "
        f"{config.max_zip_size_mb} MB) -> Free Tesseract OCR karke ocr.json + AI prompt bhejunga.\n"
        "2. ocr.json ko kisi bhi AI (ChatGPT/Gemini/Claude) se Hinglish me translate karke "
        "translated .JSON wapas yahan bhejo -> English ki jagah Hinglish replace karke clean final JSON bhejunga!\n\n"
        "COMMANDS:\n"
        "/start - Welcome\n"
        "/prompt - Copy-paste Hinglish dubbing prompt\n"
        "/help - Rules & limits\n"
        "/status - Saved OCR chapters & bot stats"
    )


def format_help_message(config: BotConfig) -> str:
    return (
        "HOW IT WORKS (ZERO API KEY!):\n\n"
        "FLOW 1 — OCR (.ZIP / .CBZ bhejo):\n"
        f"- Max ZIP size: {config.max_zip_size_mb} MB\n"
        "- Free Tesseract OCR runs right on GitHub Actions server.\n"
        "- Original ocr.json alag save rehta hai.\n\n"
        "FLOW 2 — REPLACE ENGLISH WITH HINGLISH (.JSON bhejo):\n"
        "- Kisi bhi AI se ocr.json translate karwao (/prompt use karo).\n"
        "- Translated .JSON wapas bhejo.\n"
        "- Bot English text ko Hinglish se replace karta hai (same page_number, id, order!).\n"
        "- Automatically checks UPPERCASE, Roman Hindi & TUM rule (no TU/TUJHE/TERE).\n\n"
        "COMMANDS: /start  /prompt  /help  /status"
    )


def format_status_message(config: BotConfig, state: StateStore) -> str:
    stats = state.state.get("stats", {})
    active = state.state.get("active_chapters", {})
    processed = state.state.get("processed_chapters", {})
    lines = [
        "BOT STATUS REPORT",
        "- OCR engine: Free offline Tesseract (no Gemini key)",
        f"- Last update offset: {state.last_update_id}",
        f"- OCR chapters done: {stats.get('total_completed', 0)}",
        f"- Failed: {stats.get('total_failed', 0)}",
        f"- Last run (UTC): {stats.get('last_run_utc') or 'Never'}",
        f"- Saved OCR records ready for merge: {len(processed)}",
    ]
    if active:
        lines.append(f"\nActive / In-progress ({len(active)}):")
        for info in active.values():
            lines.append(
                f"- {info.get('file_name')} [{info.get('status')}] "
                f"OCR {info.get('ocr_done_pages', 0)}/{info.get('total_pages', '?')}"
            )
    else:
        lines.append("\nIdle — send a chapter .ZIP or translated .JSON anytime!")
    return "\n".join(lines)


def _find_matching_ocr_doc(
    state: StateStore,
    chat_id: int,
    user_json: Any,
) -> Optional[Dict[str, Any]]:
    """Find saved original ocr.json by chapter_id or most recent OCR chapter for this chat."""
    # 1. Exact chapter_id match if AI kept it
    if isinstance(user_json, dict) and user_json.get("chapter_id"):
        cid = str(user_json["chapter_id"]).strip()
        doc = state.load_ocr_json(cid)
        if doc:
            return doc

    # 2. Fallback: latest OCR chapter uploaded by the same chat
    candidates: List[tuple[str, str]] = []
    seen_cids = set()
    for record in state.state.get("processed_chapters", {}).values():
        if int(record.get("chat_id", 0)) != chat_id:
            continue
        cid = str(record.get("chapter_id", ""))
        if not cid or cid in seen_cids:
            continue
        seen_cids.add(cid)
        candidates.append((str(record.get("completed_at", "")), cid))

    candidates.sort(reverse=True)
    for _, cid in candidates:
        doc = state.load_ocr_json(cid)
        if doc:
            return doc
    return None


def _execute_ocr_job(
    meta: Dict[str, Any],
    config: BotConfig,
    state: StateStore,
    telegram: TelegramClient,
    deadline_monotonic: float,
) -> None:
    chapter_id = meta["chapter_id"]
    chat_id = int(meta["chat_id"])
    message_id = meta.get("message_id")
    file_id = meta["file_id"]
    file_name = meta["file_name"]
    work_dir = config.work_dir / chapter_id
    zip_path = work_dir / "chapter.zip"
    extract_dir = work_dir / "pages"

    try:
        work_dir.mkdir(parents=True, exist_ok=True)
        if not zip_path.exists():
            logger.info("Downloading chapter %s (%s)", chapter_id, file_name)
            telegram.download_file(file_id, zip_path)

        content_hash = compute_sha256(zip_path)
        sha_dedup_key = f"{chat_id}:sha256:{content_hash}"
        if not meta.get("sha_dedup_key"):
            meta["sha_dedup_key"] = sha_dedup_key
            if state.is_chapter_processed(sha_dedup_key):
                prev = state.get_processed_info(sha_dedup_key) or {}
                state.state["active_chapters"].pop(chapter_id, None)
                state.save()
                telegram.send_message(
                    chat_id,
                    f"Skipping '{file_name}' — exact same chapter ka OCR pehle hi ho chuka hai "
                    f"({prev.get('completed_at', 'earlier run')}).",
                    reply_to_message_id=message_id,
                )
                return
            state.upsert_active_chapter(meta)

        extracted_images = safe_extract_images(zip_path, extract_dir, config)
        outcome = run_ocr_for_chapter(
            meta=meta,
            extracted_images=extracted_images,
            extract_root=extract_dir,
            config=config,
            state=state,
            deadline_monotonic=deadline_monotonic,
        )

        if outcome.status == "paused":
            telegram.send_message(
                chat_id,
                f"[{file_name}]\n{outcome.message}",
                reply_to_message_id=message_id,
            )
            return

        # Deliver ocr.json + ready prompt for any AI
        out_name = f"{Path(file_name).stem}_ocr.json"
        delivery_path = work_dir / out_name
        shutil.copyfile(outcome.ocr_path, delivery_path)

        caption = (
            f"OCR DONE: {file_name}\n"
            f"Pages: {outcome.total_pages} | Bubbles: {outcome.bubble_count}\n"
            "Ab is JSON ko kisi bhi AI se Hinglish me translate karke wapas bhej do!\n"
            "Prompt ke liye /prompt dabao."
        )
        telegram.send_document(
            chat_id=chat_id,
            file_path=delivery_path,
            caption=caption,
            reply_to_message_id=message_id,
        )
        telegram.send_message(chat_id, HINGLISH_PROMPT_TEXT)

        dedup_keys = [meta.get("unique_dedup_key", ""), meta.get("sha_dedup_key", "")]
        state.mark_chapter_completed(
            chapter_id=chapter_id,
            dedup_keys=dedup_keys,
            file_name=file_name,
            page_count=outcome.total_pages,
            bubble_count=outcome.bubble_count,
            chat_id=chat_id,
        )
        logger.info("OCR completed for %s (%s)", chapter_id, file_name)
        shutil.rmtree(work_dir, ignore_errors=True)

    except (ChapterProcessingError, TelegramAPIError) as exc:
        logger.error("Chapter %s failed: %s", chapter_id, exc)
        state.mark_chapter_failed(chapter_id, str(exc))
        try:
            telegram.send_message(
                chat_id,
                f"ERROR '{file_name}':\n{exc}",
                reply_to_message_id=message_id,
            )
        except TelegramAPIError:
            pass
    except Exception as exc:
        logger.exception("Unexpected error processing %s", chapter_id)
        state.mark_chapter_failed(chapter_id, str(exc))
        try:
            telegram.send_message(
                chat_id,
                f"Unexpected error '{file_name}': {exc}",
                reply_to_message_id=message_id,
            )
        except TelegramAPIError:
            pass


def _handle_json_merge_upload(
    chat_id: int,
    message_id: Optional[int],
    document: Dict[str, Any],
    config: BotConfig,
    state: StateStore,
    telegram: TelegramClient,
) -> None:
    """Receive user's AI-translated JSON, replace English text in original ocr.json, validate & reply."""
    file_name = str(document.get("file_name") or "translated.json")
    file_id = str(document.get("file_id") or "")
    file_size = int(document.get("file_size") or 0)

    if file_size > config.max_json_bytes:
        telegram.send_message(
            chat_id,
            f"JSON file bahut badi hai (limit {config.max_json_size_mb} MB).",
            message_id,
        )
        return

    work_dir = config.work_dir / f"merge_{int(time.time())}_{chat_id}"
    work_dir.mkdir(parents=True, exist_ok=True)
    incoming_path = work_dir / "incoming.json"

    try:
        telegram.download_file(file_id, incoming_path)
        raw_text = incoming_path.read_text(encoding="utf-8-sig").strip()
        # Strip accidental markdown code fences pasted from ChatGPT/Gemini web
        if raw_text.startswith("```"):
            lines = raw_text.splitlines()
            if lines and lines[0].startswith("```"):
                lines = lines[1:]
            if lines and lines[-1].strip() == "```":
                lines = lines[:-1]
            raw_text = "\n".join(lines).strip()

        user_json = json.loads(raw_text)
        ocr_doc = _find_matching_ocr_doc(state, chat_id, user_json)

        if ocr_doc is not None:
            merged_doc, validation, replaced, missing = merge_english_with_hinglish(
                ocr_data=ocr_doc,
                user_translated_data=user_json,
                auto_uppercase=config.auto_uppercase_on_merge,
            )
            chapter_id = str(ocr_doc["chapter_id"])
            state.save_translated_json(chapter_id, merged_doc)
            base_stem = Path(ocr_doc.get("source_zip", file_name)).stem
            out_path = work_dir / f"{base_stem}_translated.json"
            out_path.write_text(
                json.dumps(merged_doc, ensure_ascii=False, indent=2) + "\n",
                encoding="utf-8",
            )
            status_line = (
                "ALL RULES PASSED!" if validation.is_valid
                else f"{len(validation.errors)} issue(s) mili — niche report dekho."
            )
            caption = (
                f"MERGED & REPLACED: {out_path.name}\n"
                f"Replaced: {replaced} bubble(s) | Missing: {missing}\n"
                f"{status_line}"
            )
        else:
            # No matching ocr.json saved yet — validate standalone JSON and uppercase safely
            validation = validate_translated_json(user_json, ocr_data=None, strict_hinglish=True)
            out_path = work_dir / f"{Path(file_name).stem}_checked.json"
            out_path.write_text(
                json.dumps(user_json, ensure_ascii=False, indent=2) + "\n",
                encoding="utf-8",
            )
            caption = (
                "No earlier ocr.json found to merge into — ran standalone validation!\n"
                f"Valid: {validation.is_valid} | Errors: {len(validation.errors)}"
            )

        telegram.send_document(
            chat_id=chat_id,
            file_path=out_path,
            caption=caption,
            reply_to_message_id=message_id,
        )
        if not validation.is_valid:
            telegram.send_message(
                chat_id,
                "Hinglish Validation Report:\n" + validation.summary(),
                reply_to_message_id=message_id,
            )
    except json.JSONDecodeError as exc:
        telegram.send_message(
            chat_id,
            f"'{file_name}' valid JSON nahi hai: {exc}\n"
            "AI se sirf pure valid JSON output copy karke save karo.",
            reply_to_message_id=message_id,
        )
    except Exception as exc:
        logger.exception("JSON merge failed for %s", file_name)
        telegram.send_message(
            chat_id,
            f"JSON merge error: {exc}",
            reply_to_message_id=message_id,
        )
    finally:
        shutil.rmtree(work_dir, ignore_errors=True)


def _handle_update(
    update: Dict[str, Any],
    config: BotConfig,
    state: StateStore,
    telegram: TelegramClient,
) -> None:
    message = update.get("message")
    if not isinstance(message, dict):
        return

    chat = message.get("chat") or {}
    chat_id = chat.get("id")
    message_id = message.get("message_id")
    if not isinstance(chat_id, int):
        return

    if not config.is_chat_allowed(chat_id):
        telegram.send_message(
            chat_id,
            "Access restricted. Owner needs to allow your chat ID.",
            reply_to_message_id=message_id,
        )
        return

    text = str(message.get("text") or "").strip()
    if text:
        cmd = text.split()[0].split("@")[0].lower()
        if cmd == "/start":
            telegram.send_message(chat_id, format_start_message(config), message_id)
            return
        if cmd == "/help":
            telegram.send_message(chat_id, format_help_message(config), message_id)
            return
        if cmd == "/prompt":
            telegram.send_message(chat_id, HINGLISH_PROMPT_TEXT, message_id)
            return
        if cmd == "/status":
            telegram.send_message(chat_id, format_status_message(config, state), message_id)
            return

    document = message.get("document")
    if not isinstance(document, dict):
        return

    file_name = str(document.get("file_name") or "file")
    lower_name = file_name.lower()

    # FLOW 2: User sends translated .JSON back -> replace English values in ocr.json
    if lower_name.endswith(".json"):
        _handle_json_merge_upload(chat_id, message_id, document, config, state, telegram)
        return

    # FLOW 1: User sends chapter .ZIP / .CBZ -> free offline Tesseract OCR
    if not (lower_name.endswith(".zip") or lower_name.endswith(".cbz")):
        telegram.send_message(
            chat_id,
            "Send either:\n"
            "• Chapter .ZIP / .CBZ (OCR ke liye)\n"
            "• Translated .JSON (English -> Hinglish replace karne ke liye)",
            message_id,
        )
        return

    file_size = int(document.get("file_size") or 0)
    if file_size > config.max_zip_bytes:
        telegram.send_message(
            chat_id,
            f"'{file_name}' {file_size / (1024 * 1024):.1f} MB hai (Telegram limit "
            f"{config.max_zip_size_mb} MB). Chhote ZIP me split karke bhejo.",
            message_id,
        )
        return

    file_id = str(document.get("file_id") or "")
    file_unique_id = str(document.get("file_unique_id") or "")
    unique_dedup_key = f"{chat_id}:tg:{file_unique_id}"

    if file_unique_id and state.is_chapter_processed(unique_dedup_key):
        prev = state.get_processed_info(unique_dedup_key) or {}
        telegram.send_message(
            chat_id,
            f"Already OCR'd '{file_name}' on {prev.get('completed_at', 'earlier run')}. "
            "Duplicate skipped.",
            message_id,
        )
        return

    for existing in state.get_resumable_chapters():
        if existing.get("unique_dedup_key") == unique_dedup_key:
            telegram.send_message(
                chat_id,
                f"'{file_name}' already queue me hai. /status dekho.",
                message_id,
            )
            return

    chapter_id = f"{int(time.time())}_{chat_id}_{file_unique_id or 'doc'}"
    meta: Dict[str, Any] = {
        "chapter_id": chapter_id,
        "chat_id": chat_id,
        "message_id": message_id,
        "file_id": file_id,
        "file_unique_id": file_unique_id,
        "unique_dedup_key": unique_dedup_key,
        "sha_dedup_key": "",
        "file_name": file_name,
        "status": "queued",
        "total_pages": 0,
        "ocr_done_pages": 0,
        "translated_done_pages": 0,
        "last_error": None,
        "created_at": utc_now_iso(),
        "updated_at": utc_now_iso(),
    }
    state.upsert_active_chapter(meta)
    telegram.send_message(
        chat_id,
        f"RECEIVED: {file_name}\nFree Tesseract OCR shuru ho raha hai (no API key needed)!",
        message_id,
    )


def run_once(config: BotConfig) -> int:
    deadline = time.monotonic() + config.run_time_budget_seconds
    state = StateStore(config)
    telegram = TelegramClient(config)

    logger.info("Starting free Tesseract OCR bot run | offset=%s", state.next_offset)

    try:
        updates = telegram.get_updates(
            offset=state.next_offset,
            timeout=config.telegram_poll_timeout_seconds,
            limit=config.max_updates_per_run,
        )
    except TelegramAPIError as exc:
        logger.error("Failed polling Telegram updates: %s", exc)
        state.save()
        return 1

    for update in updates:
        update_id = int(update.get("update_id", 0))
        try:
            _handle_update(update, config, state, telegram)
        except Exception:
            logger.exception("Failed handling update_id=%s", update_id)
        finally:
            if update_id > 0:
                state.mark_update_seen(update_id)
                state.save()

    pending = state.get_resumable_chapters()
    for meta in pending:
        if time.monotonic() >= deadline:
            logger.info("Time budget reached; remaining chapters will resume next run.")
            break
        _execute_ocr_job(meta, config, state, telegram, deadline)

    state.save()
    logger.info("Run finished cleanly | last_update_id=%s", state.last_update_id)
    return 0


def main() -> int:
    try:
        config = load_config(require_secrets=True)
    except Exception as exc:
        logger.error("Configuration error: %s", exc)
        return 2
    return run_once(config)


if __name__ == "__main__":
    sys.exit(main())
