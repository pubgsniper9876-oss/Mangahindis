"""Persistent state store for Telegram offsets, deduplication, and chapter checkpoints."""

from __future__ import annotations

import json
import os
import tempfile
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Dict, Optional

from config import BotConfig


def utc_now_iso() -> str:
    return datetime.now(timezone.utc).replace(microsecond=0).isoformat()


def atomic_write_json(path: Path, payload: Dict[str, Any]) -> None:
    """Atomically write JSON so crashes or runner timeouts never corrupt state."""
    path.parent.mkdir(parents=True, exist_ok=True)
    fd, tmp_name = tempfile.mkstemp(prefix=".tmp_", suffix=".json", dir=str(path.parent))
    try:
        with os.fdopen(fd, "w", encoding="utf-8") as fh:
            json.dump(payload, fh, ensure_ascii=False, indent=2)
            fh.write("\n")
            fh.flush()
            os.fsync(fh.fileno())
        os.replace(tmp_name, path)
    except Exception:
        if os.path.exists(tmp_name):
            os.unlink(tmp_name)
        raise


def read_json(path: Path, default: Optional[Dict[str, Any]] = None) -> Dict[str, Any]:
    if not path.exists():
        return {} if default is None else dict(default)
    with path.open("r", encoding="utf-8") as fh:
        data = json.load(fh)
    return data if isinstance(data, dict) else {}


class StateStore:
    """Manages persistent polling offset, chapter dedup keys, and resume checkpoints."""

    def __init__(self, config: BotConfig) -> None:
        self.config = config
        self.config.ensure_directories()
        self.state = self._load_state()

    def _default_state(self) -> Dict[str, Any]:
        return {
            "last_update_id": 0,
            "processed_chapters": {},
            "active_chapters": {},
            "stats": {
                "total_completed": 0,
                "total_failed": 0,
                "last_run_utc": None,
            },
        }

    def _load_state(self) -> Dict[str, Any]:
        data = read_json(self.config.state_file, self._default_state())
        data.setdefault("last_update_id", 0)
        data.setdefault("processed_chapters", {})
        data.setdefault("active_chapters", {})
        data.setdefault("stats", {"total_completed": 0, "total_failed": 0, "last_run_utc": None})
        return data

    def save(self) -> None:
        self.state["stats"]["last_run_utc"] = utc_now_iso()
        atomic_write_json(self.config.state_file, self.state)

    @property
    def last_update_id(self) -> int:
        return int(self.state.get("last_update_id", 0))

    @property
    def next_offset(self) -> Optional[int]:
        last = self.last_update_id
        return last + 1 if last > 0 else None

    def mark_update_seen(self, update_id: int) -> None:
        if update_id > self.last_update_id:
            self.state["last_update_id"] = update_id

    def is_chapter_processed(self, dedup_key: str) -> bool:
        return dedup_key in self.state["processed_chapters"]

    def get_processed_info(self, dedup_key: str) -> Optional[Dict[str, Any]]:
        return self.state["processed_chapters"].get(dedup_key)

    def mark_chapter_completed(
        self,
        chapter_id: str,
        dedup_keys: list[str],
        file_name: str,
        page_count: int,
        bubble_count: int,
        chat_id: int,
    ) -> None:
        record = {
            "chapter_id": chapter_id,
            "file_name": file_name,
            "chat_id": chat_id,
            "page_count": page_count,
            "bubble_count": bubble_count,
            "completed_at": utc_now_iso(),
        }
        for key in dedup_keys:
            if key:
                self.state["processed_chapters"][key] = record
        self.state["active_chapters"].pop(chapter_id, None)
        self.state["stats"]["total_completed"] = int(
            self.state["stats"].get("total_completed", 0)
        ) + 1

        meta = self.load_chapter_meta(chapter_id)
        if meta:
            meta["status"] = "completed"
            meta["updated_at"] = utc_now_iso()
            self.save_chapter_meta(chapter_id, meta)
        self.save()

    def mark_chapter_failed(self, chapter_id: str, error_message: str) -> None:
        meta = self.load_chapter_meta(chapter_id)
        if meta:
            meta["status"] = "failed"
            meta["last_error"] = error_message[:1000]
            meta["updated_at"] = utc_now_iso()
            self.save_chapter_meta(chapter_id, meta)
        if chapter_id in self.state["active_chapters"]:
            self.state["active_chapters"][chapter_id]["status"] = "failed"
            self.state["active_chapters"][chapter_id]["last_error"] = error_message[:500]
            self.state["active_chapters"][chapter_id]["updated_at"] = utc_now_iso()
        self.state["stats"]["total_failed"] = int(
            self.state["stats"].get("total_failed", 0)
        ) + 1
        self.save()

    def upsert_active_chapter(self, meta: Dict[str, Any]) -> None:
        chapter_id = meta["chapter_id"]
        meta["updated_at"] = utc_now_iso()
        self.save_chapter_meta(chapter_id, meta)
        self.state["active_chapters"][chapter_id] = {
            "chapter_id": chapter_id,
            "chat_id": meta["chat_id"],
            "file_name": meta["file_name"],
            "status": meta["status"],
            "total_pages": meta.get("total_pages", 0),
            "ocr_done_pages": meta.get("ocr_done_pages", 0),
            "translated_done_pages": meta.get("translated_done_pages", 0),
            "last_error": meta.get("last_error"),
            "updated_at": meta["updated_at"],
        }
        self.save()

    def get_resumable_chapters(self) -> list[Dict[str, Any]]:
        resumable = []
        for chapter_id, summary in list(self.state["active_chapters"].items()):
            status = summary.get("status")
            if status in {"queued", "ocr_in_progress", "translate_in_progress", "paused"}:
                meta = self.load_chapter_meta(chapter_id)
                if meta:
                    resumable.append(meta)
        resumable.sort(key=lambda m: m.get("created_at", ""))
        return resumable

    def chapter_dir(self, chapter_id: str) -> Path:
        path = self.config.chapters_dir / chapter_id
        path.mkdir(parents=True, exist_ok=True)
        return path

    def chapter_meta_path(self, chapter_id: str) -> Path:
        return self.chapter_dir(chapter_id) / "meta.json"

    def chapter_ocr_path(self, chapter_id: str) -> Path:
        return self.chapter_dir(chapter_id) / "ocr.json"

    def chapter_translated_path(self, chapter_id: str) -> Path:
        return self.chapter_dir(chapter_id) / "translated.json"

    def save_chapter_meta(self, chapter_id: str, meta: Dict[str, Any]) -> None:
        atomic_write_json(self.chapter_meta_path(chapter_id), meta)

    def load_chapter_meta(self, chapter_id: str) -> Optional[Dict[str, Any]]:
        path = self.chapter_meta_path(chapter_id)
        if not path.exists():
            return None
        return read_json(path)

    def save_ocr_json(self, chapter_id: str, data: Dict[str, Any]) -> None:
        atomic_write_json(self.chapter_ocr_path(chapter_id), data)

    def load_ocr_json(self, chapter_id: str) -> Optional[Dict[str, Any]]:
        path = self.chapter_ocr_path(chapter_id)
        if not path.exists():
            return None
        return read_json(path)

    def save_translated_json(self, chapter_id: str, data: Dict[str, Any]) -> None:
        atomic_write_json(self.chapter_translated_path(chapter_id), data)

    def load_translated_json(self, chapter_id: str) -> Optional[Dict[str, Any]]:
        path = self.chapter_translated_path(chapter_id)
        if not path.exists():
            return None
        return read_json(path)
