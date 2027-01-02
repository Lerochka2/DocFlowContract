"""вызывает внутренний OCR-сервис без сохранения текста страницы."""

import json
from urllib.error import HTTPError
from urllib.parse import urlsplit
import urllib.request


MAX_RESPONSE_BYTES = 5 * 1024 * 1024


class OcrServiceUnavailable(Exception):
    """сигнализирует временный сбой OCR для повторной обработки пакета."""


class OcrPageRejected(RuntimeError):
    """отмечает страницу, которую повтор запроса не сможет исправить."""


class RemoteOcrClient:
    """передаёт одну PDF-страницу по защищённому токеном внутреннему API."""

    def __init__(self, base_url: str, token: str) -> None:
        parsed = urlsplit(base_url)
        if (
            parsed.scheme not in {"http", "https"}
            or not parsed.hostname
            or parsed.username
            or parsed.password
            or parsed.query
            or parsed.fragment
            or parsed.path not in {"", "/"}
        ):
            raise ValueError("Invalid internal OCR URL")
        if not token:
            raise ValueError("Internal OCR token is required")
        self.url = base_url.rstrip("/") + "/internal/ocr-page"
        self.token = token

    def recognize(self, page_pdf: bytes, timeout: float) -> str:
        """возвращает распознанный текст или сигнал для повторной обработки."""
        request = urllib.request.Request(
            self.url,
            data=page_pdf,
            headers={
                "Content-Type": "application/pdf",
                "X-DocFlow-Token": self.token,
            },
            method="POST",
        )
        try:
            with urllib.request.urlopen(request, timeout=timeout) as response:
                if getattr(response, "status", 200) != 200:
                    raise OcrServiceUnavailable("OCR unavailable")
                payload = response.read(MAX_RESPONSE_BYTES + 1)
            if len(payload) > MAX_RESPONSE_BYTES:
                raise OcrServiceUnavailable("OCR response too large")
            result = json.loads(payload)
            if not isinstance(result, dict) or not isinstance(result.get("text"), str):
                raise OcrServiceUnavailable("Invalid OCR response")
            return result["text"]
        except HTTPError as exception:
            if exception.code in {400, 413}:
                raise OcrPageRejected("OCR page rejected") from exception
            raise OcrServiceUnavailable("OCR unavailable") from exception
        except (OSError, ValueError, UnicodeError) as exception:
            raise OcrServiceUnavailable("OCR unavailable") from exception
