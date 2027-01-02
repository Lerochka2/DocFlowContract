"""Regression tests for incomplete and visibly corrupted PDF text."""

import unittest
import asyncio
from unittest.mock import patch

import pymupdf

from app.services.pdf_text_extractor import PdfTextExtractor
from test_pdf_ocr import make_pdf


CONFIDENT_CONTRACT = (
    "Договор поставки. Поставщик обязуется передать товар, "
    "покупатель обязуется принять и оплатить товар. Предмет договора, "
    "цена договора, порядок расчетов, ответственность сторон."
)


class PdfResilienceTest(unittest.TestCase):
    def test_repeated_ocr_noise_never_auto_accepts_a_confident_prediction(self):
        from app.main import analyze_pdf_content

        repeated = ("договор " * 16).strip()
        extracted = {
            "page_count": 1,
            "character_count": len(repeated),
            "has_text": True,
            "requires_ocr": False,
            "ocr_used": True,
            "text": repeated,
            "page_texts": [repeated],
        }
        classification = {
            "document_type": "CONTRACT",
            "confidence": 0.99,
            "review_required": False,
            "model_version": "test",
            "probabilities": {"CONTRACT": 0.99},
            "explanation": {
                "method": "tfidf_logreg_margin",
                "compared_with": "APPENDIX",
                "supporting": [],
                "opposing": [],
            },
        }
        with (
            patch("app.main.pdf_text_extractor.extract", return_value=extracted),
            patch("app.main.document_classifier.classify", return_value=classification),
        ):
            result = analyze_pdf_content("noisy.pdf", b"%PDF-1.4")

        self.assertTrue(result["reviewRequired"])
        self.assertFalse(result["classificationAccepted"])
        self.assertIsNone(result["documentType"])
        self.assertEqual(
            ["Повторяющийся текст: возможно, ошибка OCR."],
            result["explanation"]["quality_warnings"],
        )
        self.assertEqual(repeated, result["text"])

    def test_ordinary_repeated_legal_terms_are_not_marked_as_noise(self):
        from app.services.text_quality import detect_text_quality_anomalies

        text = " ".join(f"договор регулирует условие {number}" for number in range(30))
        self.assertEqual([], detect_text_quality_anomalies(text))

    def test_long_single_letter_ocr_artifact_requires_review(self):
        from app.services.text_quality import detect_text_quality_anomalies

        text = CONFIDENT_CONTRACT + "\n" + "ш" * 35
        self.assertEqual(
            ["Длинная последовательность одинаковых букв: возможно, ошибка OCR."],
            detect_text_quality_anomalies(text),
        )

    def test_short_separators_and_alphanumeric_codes_are_not_ocr_artifacts(self):
        from app.services.text_quality import detect_text_quality_anomalies

        text = "Договор № АААААААААААААААААААААААААА. " + "-" * 40
        self.assertEqual([], detect_text_quality_anomalies(text))

    def test_repeated_native_pdf_text_is_not_treated_as_ocr_failure(self):
        from app.main import analyze_pdf_content

        repeated = ("договор " * 16).strip()
        extracted = {
            "page_count": 1,
            "character_count": len(repeated),
            "has_text": True,
            "requires_ocr": False,
            "ocr_used": False,
            "text": repeated,
            "page_texts": [repeated],
        }
        classification = {
            "document_type": "CONTRACT",
            "confidence": 0.99,
            "review_required": False,
            "model_version": "test",
            "probabilities": {"CONTRACT": 0.99},
            "explanation": None,
        }
        with (
            patch("app.main.pdf_text_extractor.extract", return_value=extracted),
            patch("app.main.document_classifier.classify", return_value=classification),
        ):
            result = analyze_pdf_content("native.pdf", b"%PDF-1.4")

        self.assertEqual([], (result["explanation"] or {}).get("quality_warnings", []))
        self.assertTrue(result["classificationAccepted"])

    def test_upload_reads_only_up_to_the_size_limit(self):
        from fastapi import HTTPException
        from app.main import read_and_validate_pdf

        class LargeUpload:
            filename = "large.pdf"
            content_type = "application/pdf"
            requested_size = None

            async def read(self, size):
                self.requested_size = size
                return b"%PDF-" + b"x" * 20

        upload = LargeUpload()
        with patch("app.main.MAX_FILE_SIZE", 10):
            with self.assertRaises(HTTPException) as failure:
                asyncio.run(read_and_validate_pdf(upload))

        self.assertEqual(11, upload.requested_size)
        self.assertEqual(400, failure.exception.status_code)

    def test_password_protected_pdf_is_rejected_before_analysis(self):
        with pymupdf.open() as source:
            source.new_page().insert_text((40, 40), "Contract")
            protected = source.tobytes(
                encryption=pymupdf.PDF_ENCRYPT_AES_256,
                owner_pw="owner-password",
                user_pw="reader-password",
            )

        with self.assertRaisesRegex(ValueError, "защищён паролем"):
            PdfTextExtractor().extract(protected)

    def test_corrupt_ocr_text_keeps_original_and_requires_manual_review(self):
        from app.main import analyze_pdf_content

        damaged = CONFIDENT_CONTRACT + "\ufffd"
        with patch.object(PdfTextExtractor, "_recognize_page", return_value=damaged):
            result = analyze_pdf_content("scan.pdf", make_pdf("scan"))

        self.assertEqual(damaged, result["text"])
        self.assertGreaterEqual(result["confidence"], 0.80)
        self.assertTrue(result["requiresOcr"])
        self.assertTrue(result["reviewRequired"])
        self.assertFalse(result["classificationAccepted"])
        self.assertIsNone(result["documentType"])

    def test_corrupt_native_text_is_not_silently_changed(self):
        damaged = CONFIDENT_CONTRACT + "\x00"
        with patch.object(pymupdf.Page, "get_text", return_value=damaged):
            result = PdfTextExtractor().extract(make_pdf("text"))

        self.assertEqual(damaged, result["text"])
        self.assertTrue(result["requires_ocr"])
        self.assertFalse(result["ocr_used"])

    def test_unreadable_page_preserves_later_pages_and_page_numbers(self):
        original_get_text = pymupdf.Page.get_text

        def read_page(page, *args, **kwargs):
            if page.number == 1:
                raise RuntimeError("damaged text stream")
            return original_get_text(page, *args, **kwargs)

        with patch.object(pymupdf.Page, "get_text", read_page):
            result = PdfTextExtractor().extract(make_pdf("text", "text", "text"))

        self.assertEqual(3, result["page_count"])
        self.assertEqual(3, len(result["page_texts"]))
        self.assertIn("ДОГОВОР", result["page_texts"][0])
        self.assertEqual("", result["page_texts"][1])
        self.assertIn("ДОГОВОР", result["page_texts"][2])
        self.assertTrue(result["requires_ocr"])

    def test_page_inspection_error_preserves_native_text(self):
        original_get_image_info = pymupdf.Page.get_image_info

        def inspect_page(page, *args, **kwargs):
            if page.number == 1:
                raise RuntimeError("damaged image metadata")
            return original_get_image_info(page, *args, **kwargs)

        with patch.object(pymupdf.Page, "get_image_info", inspect_page):
            result = PdfTextExtractor().extract(make_pdf("text", "text"))

        self.assertIn("ДОГОВОР", result["page_texts"][0])
        self.assertIn("ДОГОВОР", result["page_texts"][1])
        self.assertTrue(result["requires_ocr"])


if __name__ == "__main__":
    unittest.main()
