"""проверяет вызов отдельного OCR и возврат временных ошибок в очередь."""

from io import BytesIO
import os
from pathlib import Path
import socket
import subprocess
import sys
import time
import unittest
from unittest.mock import patch
from urllib.error import HTTPError

from fastapi import HTTPException

from app.services.pdf_text_extractor import PdfTextExtractor
from app.services.remote_ocr import OcrServiceUnavailable, RemoteOcrClient
from test_pdf_ocr import make_pdf


class RemoteOcrTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        with socket.socket() as listener:
            listener.bind(("127.0.0.1", 0))
            port = listener.getsockname()[1]
        cls.base = f"http://127.0.0.1:{port}"
        environment = {**os.environ, "DOCFLOW_AI_INTERNAL_TOKEN": "test-secret"}
        cls.process = subprocess.Popen(
            [
                sys.executable,
                "-B",
                "-m",
                "uvicorn",
                "app.ocr_api:app",
                "--host",
                "127.0.0.1",
                "--port",
                str(port),
            ],
            cwd=Path(__file__).resolve().parents[1],
            env=environment,
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
            creationflags=subprocess.CREATE_NO_WINDOW if os.name == "nt" else 0,
        )
        cls.addClassCleanup(cls.stop_server)
        import urllib.request

        for _ in range(100):
            try:
                with urllib.request.urlopen(cls.base + "/health", timeout=1):
                    return
            except OSError:
                if cls.process.poll() is not None:
                    raise RuntimeError("OCR test server failed to start")
                time.sleep(0.1)
        raise RuntimeError("OCR test server startup timeout")

    @classmethod
    def stop_server(cls):
        cls.process.terminate()
        try:
            cls.process.wait(timeout=5)
        except subprocess.TimeoutExpired:
            cls.process.kill()
            cls.process.wait(timeout=5)

    def test_real_remote_ocr_extracts_scan(self):
        result = PdfTextExtractor(
            ocr_base_url=self.base, ocr_token="test-secret"
        ).extract(make_pdf("scan"))
        self.assertIn("договор", result["text"].lower())
        self.assertTrue(result["ocr_used"])
        self.assertFalse(result["requires_ocr"])

    def test_wrong_token_and_bad_response_are_retryable_failures(self):
        with self.assertRaises(OcrServiceUnavailable):
            PdfTextExtractor(ocr_base_url=self.base, ocr_token="wrong").extract(
                make_pdf("scan")
            )
        with patch(
            "app.services.remote_ocr.urllib.request.urlopen",
            return_value=BytesIO(b'{"wrong":1}'),
        ):
            with self.assertRaises(OcrServiceUnavailable):
                RemoteOcrClient(self.base, "test-secret").recognize(b"%PDF-test", 1)

    def test_unavailable_ocr_does_not_affect_native_pdf(self):
        extractor = PdfTextExtractor(
            ocr_base_url="http://127.0.0.1:9", ocr_token="test-secret"
        )
        self.assertIn("ДОГОВОР", extractor.extract(make_pdf("text"))["text"])
        with self.assertRaises(OcrServiceUnavailable):
            extractor.extract(make_pdf("scan"))

    def test_permanently_rejected_page_goes_to_manual_review(self):
        oversized = HTTPError(
            self.base + "/internal/ocr-page", 413, "too large", {}, None
        )
        with patch(
            "app.services.remote_ocr.urllib.request.urlopen", side_effect=oversized
        ):
            result = PdfTextExtractor(
                ocr_base_url=self.base, ocr_token="test-secret"
            ).extract(make_pdf("scan"))
        self.assertFalse(result["ocr_used"])
        self.assertTrue(result["requires_ocr"])

    def test_unexpected_media_type_is_retryable_service_failure(self):
        media_type_error = HTTPError(
            self.base + "/internal/ocr-page", 415, "unsupported media type", {}, None
        )
        with patch(
            "app.services.remote_ocr.urllib.request.urlopen",
            side_effect=media_type_error,
        ):
            with self.assertRaises(OcrServiceUnavailable):
                RemoteOcrClient(self.base, "test-secret").recognize(b"%PDF-test", 1)


class RemoteOcrHttpMappingTest(unittest.IsolatedAsyncioTestCase):
    async def test_unavailable_ocr_returns_503_for_batch_retry(self):
        from app.main import run_pdf_task

        def unavailable():
            raise OcrServiceUnavailable("OCR unavailable")

        with self.assertRaises(HTTPException) as error:
            await run_pdf_task(unavailable)
        self.assertEqual(503, error.exception.status_code)


if __name__ == "__main__":
    unittest.main()
