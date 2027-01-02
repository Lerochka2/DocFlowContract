import logging
import os
from pathlib import Path
import subprocess
import sys
import time
import unicodedata

import pymupdf

from app.services.remote_ocr import RemoteOcrClient


LOGGER = logging.getLogger(__name__)
DEFAULT_TESSDATA = Path(__file__).resolve().parents[2] / "models" / "tessdata"
MAX_OCR_PAGES = 20
PAGE_TIMEOUT_SECONDS = 20
DOCUMENT_TIMEOUT_SECONDS = 45


class PdfTextExtractor:
    """извлекает текст из PDF и применяет OCR к страницам со сканами."""

    def __init__(
        self,
        tessdata: str | Path | None = None,
        ocr_base_url: str | None = None,
        ocr_token: str | None = None,
    ) -> None:
        """находит каталог с русской и английской языковыми моделями OCR."""
        self.tessdata = Path(
            tessdata or os.getenv("TESSDATA_PREFIX") or DEFAULT_TESSDATA
        )
        base_url = (
            ocr_base_url
            if ocr_base_url is not None
            else os.getenv("DOCFLOW_OCR_BASE_URL", "")
        )
        token = (
            ocr_token
            if ocr_token is not None
            else os.getenv("DOCFLOW_AI_INTERNAL_TOKEN", "")
        )
        self.remote_ocr = RemoteOcrClient(base_url, token) if base_url else None

    def _recognize_page(self, document, page_number: int, timeout: float) -> str:
        """распознаёт одну страницу в отдельном процессе с ограничением времени."""
        with pymupdf.open() as single_page:
            single_page.insert_pdf(document, from_page=page_number, to_page=page_number)
            payload = single_page.tobytes()
        if self.remote_ocr:
            return self.remote_ocr.recognize(payload, timeout)
        if not all(
            (self.tessdata / f"{lang}.traineddata").is_file() for lang in ("rus", "eng")
        ):
            raise RuntimeError(
                "OCR language data unavailable; see ai-service/README.md"
            )
        process = subprocess.run(
            [sys.executable, "-B", str(Path(__file__).with_name("ocr_worker.py")), "."],
            # в Windows путь к моделям с кириллицей передаём через рабочий каталог.
            cwd=self.tessdata.resolve(),
            input=payload,
            capture_output=True,
            timeout=timeout,
            check=True,
            creationflags=subprocess.CREATE_NO_WINDOW if os.name == "nt" else 0,
        )
        return process.stdout.decode("utf-8").strip()

    @staticmethod
    def _needs_ocr(page, text: str) -> bool:
        """определяет, есть ли на странице крупное изображение или скан без текста."""
        images = page.get_image_info()
        if not text:
            return bool(images or page.get_drawings())
        page_area = page.rect.get_area()
        return any(
            ((pymupdf.Rect(info["bbox"]) * page.rotation_matrix) & page.rect).get_area()
            >= 0.20 * page_area
            for info in images
        )

    @staticmethod
    def _has_text_corruption(text: str) -> bool:
        """Find unambiguous decoding damage without changing legal text."""
        return any(
            char == "\ufffd"
            or (unicodedata.category(char) in {"Cc", "Cs"} and char not in "\t\n\r")
            for char in text
        )

    def extract(self, file_bytes: bytes) -> dict:
        """собирает текст всех страниц; для сканов вызывает OCR с ограничением времени."""
        try:
            document = pymupdf.open(
                stream=file_bytes,
                filetype="pdf",
            )
        except Exception as exception:
            raise ValueError("Не удалось открыть PDF-файл") from exception

        try:
            if document.needs_pass:
                raise ValueError(
                    "PDF защищён паролем; загрузите доступный для чтения файл"
                )
            if document.page_count == 0:
                raise ValueError("PDF не содержит страниц")
            pages_text: list[str] = []
            ocr_used = False
            requires_ocr = False
            ocr_attempts = 0
            started = time.monotonic()

            for page_number in range(document.page_count):
                page_text = ""
                try:
                    page = document[page_number]
                    page_text = page.get_text("text").strip()
                    if self._has_text_corruption(page_text):
                        requires_ocr = True

                    if self._needs_ocr(page, page_text):
                        # сохраняем найденный текст и дополняем его OCR на страницах со сканами или крупными изображениями.
                        remaining = DOCUMENT_TIMEOUT_SECONDS - (
                            time.monotonic() - started
                        )
                        if ocr_attempts >= MAX_OCR_PAGES or remaining <= 0:
                            requires_ocr = True
                        else:
                            ocr_attempts += 1
                            try:
                                recognized = self._recognize_page(
                                    document,
                                    page_number,
                                    min(PAGE_TIMEOUT_SECONDS, remaining),
                                )
                                ocr_used = True
                                if recognized:
                                    if self._has_text_corruption(recognized):
                                        requires_ocr = True
                                    # сохраняем встроенный текст и добавляем только новые строки OCR.
                                    native_lines = {
                                        " ".join(line.casefold().split())
                                        for line in page_text.splitlines()
                                    }
                                    additional = [
                                        line
                                        for line in recognized.splitlines()
                                        if " ".join(line.casefold().split())
                                        not in native_lines
                                    ]
                                    page_text = "\n".join(
                                        filter(None, [page_text, "\n".join(additional)])
                                    )
                                else:
                                    requires_ocr = True
                            except (
                                RuntimeError,
                                OSError,
                                subprocess.SubprocessError,
                                UnicodeError,
                            ):
                                LOGGER.warning(
                                    "OCR incomplete on page %s", page_number + 1
                                )
                                requires_ocr = True
                except (RuntimeError, ValueError, OSError, UnicodeError, IndexError):
                    LOGGER.warning("PDF page incomplete on page %s", page_number + 1)
                    requires_ocr = True

                # пустые страницы сохраняем, чтобы индекс соответствовал номеру страницы PDF.
                pages_text.append(page_text)

            text = "\n\n".join(
                page_text for page_text in pages_text if page_text
            ).strip()

            return {
                "page_count": document.page_count,
                "page_texts": pages_text,
                "text": text,
                "character_count": len(text),
                "has_text": bool(text),
                "ocr_used": ocr_used,
                "requires_ocr": requires_ocr or not bool(text),
            }

        finally:
            document.close()
