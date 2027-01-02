"""проверяет изолированный OCR API и его безопасный вход."""

import unittest
from unittest.mock import patch
import subprocess

import pymupdf
from fastapi.testclient import TestClient

from app import ocr_api
from test_pdf_ocr import make_pdf


class OcrServiceTest(unittest.TestCase):
    def setUp(self):
        self.client = TestClient(ocr_api.app)
        self.pdf = make_pdf("scan")

    def post(self, body=None, headers=None):
        return self.client.post(
            "/internal/ocr-page",
            content=self.pdf if body is None else body,
            headers={"Content-Type": "application/pdf", **(headers or {})},
        )

    def test_requires_configured_token_and_rejects_wrong_token(self):
        with patch.dict("os.environ", {"DOCFLOW_AI_INTERNAL_TOKEN": "secret"}):
            self.assertEqual(403, self.post().status_code)
            self.assertEqual(
                403, self.post(headers={"X-DocFlow-Token": "wrong"}).status_code
            )
            with patch.dict("os.environ", {"DOCFLOW_AI_INTERNAL_TOKEN": ""}):
                self.assertEqual(
                    503, self.post(headers={"X-DocFlow-Token": "secret"}).status_code
                )

    def test_rejects_invalid_content_type_size_and_multiple_pages(self):
        with patch.dict("os.environ", {"DOCFLOW_AI_INTERNAL_TOKEN": "secret"}):
            token = {"X-DocFlow-Token": "secret"}
            self.assertEqual(
                415,
                self.post(headers={**token, "Content-Type": "text/plain"}).status_code,
            )
            self.assertEqual(400, self.post(body=b"not pdf", headers=token).status_code)
            with patch.object(ocr_api, "MAX_PAGE_BYTES", 10):
                self.assertEqual(413, self.post(headers=token).status_code)
            with pymupdf.open() as two_pages:
                two_pages.new_page()
                two_pages.new_page()
                self.assertEqual(
                    400, self.post(body=two_pages.tobytes(), headers=token).status_code
                )

    def test_recognizes_real_russian_scan(self):
        with patch.dict("os.environ", {"DOCFLOW_AI_INTERNAL_TOKEN": "secret"}):
            response = self.post(headers={"X-DocFlow-Token": "secret"})
        self.assertEqual(200, response.status_code)
        self.assertIn("договор", response.json()["text"].lower())
        self.assertIn("поставки", response.json()["text"].lower())

    def test_metrics_are_available_without_document_text(self):
        response = self.client.get("/metrics/")
        self.assertEqual(200, response.status_code)
        self.assertNotIn(b"%PDF-", response.content)
        self.assertIn(b"docflow_ocr_models_ready 1.0", response.content)
        with patch.object(ocr_api, "_models_ready", return_value=False):
            self.assertIn(
                b"docflow_ocr_models_ready 0.0", self.client.get("/metrics/").content
            )

    def test_worker_failure_increments_operational_metric(self):
        with (
            patch.dict("os.environ", {"DOCFLOW_AI_INTERNAL_TOKEN": "secret"}),
            patch.object(
                ocr_api,
                "_recognize",
                side_effect=subprocess.CalledProcessError(1, "ocr_worker"),
            ),
            patch.object(ocr_api.OCR_WORKER_FAILURES, "inc") as count_failure,
        ):
            response = self.post(headers={"X-DocFlow-Token": "secret"})
        self.assertEqual(503, response.status_code)
        count_failure.assert_called_once_with()
        self.assertIn(
            b"docflow_ocr_worker_ready 0.0", self.client.get("/metrics/").content
        )
        with (
            patch.dict("os.environ", {"DOCFLOW_AI_INTERNAL_TOKEN": "secret"}),
            patch.object(ocr_api, "_recognize", return_value="договор"),
        ):
            response = self.post(headers={"X-DocFlow-Token": "secret"})
        self.assertEqual(200, response.status_code)
        self.assertIn(
            b"docflow_ocr_worker_ready 1.0", self.client.get("/metrics/").content
        )


if __name__ == "__main__":
    unittest.main()
