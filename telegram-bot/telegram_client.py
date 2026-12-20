"""Telegram Bot API wrapper with retry, rate-limit backoff, and token redaction."""

from __future__ import annotations

import logging
import time
from pathlib import Path
from typing import Any, Dict, List, Optional

import requests

from config import BotConfig

logger = logging.getLogger(__name__)


class TelegramAPIError(RuntimeError):
    """Raised when the Telegram Bot API returns a permanent or exhausted error."""


class TelegramClient:
    """Thin, reliable client for the official Telegram Bot API."""

    def __init__(self, config: BotConfig) -> None:
        self.config = config
        self._base_url = f"https://api.telegram.org/bot{config.telegram_bot_token}"
        self._file_base_url = f"https://api.telegram.org/file/bot{config.telegram_bot_token}"
        self._session = requests.Session()

    def _redact(self, message: str) -> str:
        token = self.config.telegram_bot_token
        return message.replace(token, "[REDACTED_TOKEN]") if token else message

    def _request(
        self,
        method: str,
        http_method: str = "POST",
        data: Optional[Dict[str, Any]] = None,
        files: Optional[Dict[str, Any]] = None,
        params: Optional[Dict[str, Any]] = None,
    ) -> Any:
        url = f"{self._base_url}/{method}"
        delay = self.config.initial_backoff_seconds
        last_error: Optional[Exception] = None

        for attempt in range(1, self.config.max_retries + 1):
            try:
                if http_method == "GET":
                    resp = self._session.get(
                        url,
                        params=params,
                        timeout=self.config.http_timeout_seconds,
                    )
                else:
                    # Reset file cursor before retries
                    if files:
                        for file_tuple in files.values():
                            fh = file_tuple[1] if isinstance(file_tuple, tuple) else file_tuple
                            if hasattr(fh, "seek"):
                                fh.seek(0)
                    resp = self._session.post(
                        url,
                        data=data,
                        files=files,
                        timeout=self.config.http_timeout_seconds,
                    )

                if resp.status_code == 429:
                    retry_after = delay
                    try:
                        body = resp.json()
                        retry_after = float(
                            body.get("parameters", {}).get("retry_after", delay)
                        )
                    except ValueError:
                        pass
                    sleep_for = min(max(retry_after, 1.0), self.config.max_backoff_seconds)
                    logger.warning(
                        "Telegram rate limit (429) on %s, attempt %d/%d; sleeping %.1fs",
                        method, attempt, self.config.max_retries, sleep_for,
                    )
                    time.sleep(sleep_for)
                    delay = min(delay * 2, self.config.max_backoff_seconds)
                    continue

                if resp.status_code >= 500:
                    raise requests.HTTPError(
                        f"Telegram HTTP {resp.status_code}: {resp.text[:250]}"
                    )

                payload = resp.json()
                if not payload.get("ok"):
                    description = str(payload.get("description", "Unknown Telegram error"))
                    error_code = payload.get("error_code", resp.status_code)
                    if error_code in {400, 401, 403, 404}:
                        raise TelegramAPIError(f"Telegram {error_code}: {self._redact(description)}")
                    raise requests.HTTPError(f"Telegram {error_code}: {description}")

                return payload.get("result")

            except TelegramAPIError:
                raise
            except (requests.RequestException, ValueError) as exc:
                last_error = exc
                if attempt == self.config.max_retries:
                    break
                logger.warning(
                    "Telegram call %s failed (%s), retry %d/%d in %.1fs",
                    method,
                    self._redact(str(exc)),
                    attempt,
                    self.config.max_retries,
                    delay,
                )
                time.sleep(delay)
                delay = min(delay * 2, self.config.max_backoff_seconds)

        raise TelegramAPIError(
            f"Telegram API '{method}' failed after {self.config.max_retries} attempts: "
            f"{self._redact(str(last_error))}"
        )

    def get_updates(
        self,
        offset: Optional[int] = None,
        timeout: Optional[int] = None,
        limit: Optional[int] = None,
    ) -> List[Dict[str, Any]]:
        params: Dict[str, Any] = {
            "timeout": self.config.telegram_poll_timeout_seconds if timeout is None else timeout,
            "limit": self.config.max_updates_per_run if limit is None else limit,
            "allowed_updates": '["message"]',
        }
        if offset is not None:
            params["offset"] = offset
        result = self._request("getUpdates", http_method="GET", params=params)
        return result if isinstance(result, list) else []

    def get_file_path(self, file_id: str) -> str:
        result = self._request("getFile", http_method="GET", params={"file_id": file_id})
        file_path = result.get("file_path") if isinstance(result, dict) else None
        if not file_path:
            raise TelegramAPIError("Telegram did not return a file_path for this document.")
        return str(file_path)

    def download_file(self, file_id: str, dest_path: Path) -> Path:
        """Download a Telegram document safely while enforcing the 20 MB bot limit."""
        remote_path = self.get_file_path(file_id)
        url = f"{self._file_base_url}/{remote_path}"
        dest_path.parent.mkdir(parents=True, exist_ok=True)
        delay = self.config.initial_backoff_seconds
        last_error: Optional[Exception] = None

        for attempt in range(1, self.config.max_retries + 1):
            try:
                with self._session.get(
                    url, stream=True, timeout=self.config.http_timeout_seconds
                ) as resp:
                    resp.raise_for_status()
                    downloaded = 0
                    with dest_path.open("wb") as fh:
                        for chunk in resp.iter_content(chunk_size=65536):
                            if not chunk:
                                continue
                            downloaded += len(chunk)
                            if downloaded > self.config.max_zip_bytes:
                                raise TelegramAPIError(
                                    f"Downloaded file exceeds limit ({self.config.max_zip_size_mb} MB)."
                                )
                            fh.write(chunk)
                return dest_path
            except TelegramAPIError:
                if dest_path.exists():
                    dest_path.unlink()
                raise
            except requests.RequestException as exc:
                last_error = exc
                if attempt == self.config.max_retries:
                    break
                logger.warning(
                    "Download failed (%s), retry %d/%d in %.1fs",
                    self._redact(str(exc)), attempt, self.config.max_retries, delay,
                )
                time.sleep(delay)
                delay = min(delay * 2, self.config.max_backoff_seconds)

        raise TelegramAPIError(
            f"Failed downloading Telegram file after {self.config.max_retries} attempts: "
            f"{self._redact(str(last_error))}"
        )

    def send_message(
        self,
        chat_id: int,
        text: str,
        reply_to_message_id: Optional[int] = None,
    ) -> None:
        """Send a message, safely chunking text longer than Telegram's 4096-char limit."""
        chunk_size = 3900
        parts = [text[i : i + chunk_size] for i in range(0, len(text), chunk_size)] or [""]
        for idx, part in enumerate(parts):
            data: Dict[str, Any] = {
                "chat_id": chat_id,
                "text": part,
                "disable_web_page_preview": True,
            }
            if idx == 0 and reply_to_message_id is not None:
                data["reply_to_message_id"] = reply_to_message_id
            self._request("sendMessage", http_method="POST", data=data)

    def send_document(
        self,
        chat_id: int,
        file_path: Path,
        caption: Optional[str] = None,
        reply_to_message_id: Optional[int] = None,
    ) -> None:
        """Upload a JSON/text document back to the user on Telegram."""
        data: Dict[str, Any] = {"chat_id": chat_id}
        if caption:
            data["caption"] = caption[:1000]
        if reply_to_message_id is not None:
            data["reply_to_message_id"] = reply_to_message_id

        with file_path.open("rb") as fh:
            files = {"document": (file_path.name, fh, "application/json")}
            self._request("sendDocument", http_method="POST", data=data, files=files)
