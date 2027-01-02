"""проверяет, что каждый уникальный PDF учитывается один раз."""

import csv
import hashlib
from pathlib import Path
import tempfile
import unittest

import joblib
import numpy as np
import pymupdf

from scripts.evaluate_classifier import evaluate


class AlwaysContractModel:
    """возвращает уверенный прогноз договора для проверки опасных автопринятий."""

    classes_ = ["CONTRACT", "AMENDMENT_CHANGE", "AMENDMENT_PROLONGATION", "APPENDIX"]

    def predict_proba(self, texts):
        return np.array([[0.97, 0.01, 0.01, 0.01] for _ in texts])


def write_pdf(root: Path, name: str, text: str) -> str:
    """создаёт небольшой PDF и возвращает хеш реально извлечённого текста."""
    path = root / name
    with pymupdf.open() as document:
        page = document.new_page()
        if text:
            page.insert_text((40, 60), text)
        document.save(path)
    with pymupdf.open(path) as document:
        extracted = "\n\n".join(
            page.get_text("text").strip() for page in document
        ).strip()
    return hashlib.sha256(extracted.encode("utf-8")).hexdigest()


class ClassifierEvaluationTest(unittest.TestCase):
    """проверяет метрики и результаты обученной модели."""

    def test_duplicate_pdfs_do_not_inflate_the_score(self):
        with tempfile.TemporaryDirectory() as temp_dir:
            root = Path(temp_dir)
            text = (
                "ДОГОВОР оказания услуг. Исполнитель обязуется выполнить "
                "работу, а Заказчик оплатить услуги. Цена договора, "
                "обязанности сторон и порядок расчетов согласованы."
            )
            with pymupdf.open() as document:
                page = document.new_page()
                font = next(
                    (
                        path
                        for path in (
                            Path("C:/Windows/Fonts/arial.ttf"),
                            Path("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"),
                        )
                        if path.is_file()
                    ),
                    None,
                )
                if font is None:
                    raise unittest.SkipTest("A Cyrillic font is required")
                page.insert_font(fontname="cyr", fontfile=str(font))
                page.insert_text((40, 60), text, fontname="cyr")
                pdf_bytes = document.tobytes()

            (root / "first.pdf").write_bytes(pdf_bytes)
            (root / "duplicate.pdf").write_bytes(pdf_bytes)

            with pymupdf.open(stream=pdf_bytes, filetype="pdf") as document:
                extracted = "\n\n".join(
                    page.get_text("text").strip() for page in document
                ).strip()
            digest = hashlib.sha256(extracted.encode("utf-8")).hexdigest()
            manifest = root / "manifest.csv"
            with manifest.open("w", encoding="utf-8", newline="") as file:
                writer = csv.DictWriter(file, fieldnames=["text_sha256", "label"])
                writer.writeheader()
                writer.writerow({"text_sha256": digest, "label": "CONTRACT"})

            results = evaluate(
                root,
                manifest,
                Path("models/document_classifier.joblib"),
            )

            self.assertEqual(2, results["matched_files"])
            self.assertEqual(1, results["known_total"])
            self.assertEqual(1, results["known_correct"])
            self.assertEqual(1, results["per_class"]["CONTRACT"]["support"])
            self.assertEqual(1, results["per_class"]["CONTRACT"]["correct"])
            self.assertEqual(1.0, results["per_class"]["CONTRACT"]["recall"])

    def test_reports_unlabelled_pdfs_missing_manifest_entries_and_empty_text(self):
        with tempfile.TemporaryDirectory() as temp_dir:
            root = Path(temp_dir)
            labelled = write_pdf(root, "labelled.pdf", "Contract for delivery")
            write_pdf(root, "unlabelled.pdf", "Unrelated office notice")
            write_pdf(root, "scan_without_native_text.pdf", "")
            manifest = root / "manifest.csv"
            with manifest.open("w", encoding="utf-8", newline="") as file:
                writer = csv.DictWriter(file, fieldnames=["text_sha256", "label"])
                writer.writeheader()
                writer.writerow({"text_sha256": labelled, "label": "CONTRACT"})
                writer.writerow({"text_sha256": "a" * 64, "label": "APPENDIX"})

            result = evaluate(root, manifest, Path("models/document_classifier.joblib"))

            self.assertEqual(3, result["pdf_files_total"])
            self.assertEqual(1, result["pdf_files_without_native_text"])
            self.assertEqual(1, result["unlabelled_unique_texts"])
            self.assertEqual(2, result["manifest_entries_total"])
            self.assertEqual(1, result["manifest_entries_missing"])
            self.assertEqual(1, result["known_total"])

    def test_counts_wrong_and_out_of_scope_auto_acceptances_together(self):
        with tempfile.TemporaryDirectory() as temp_dir:
            root = Path(temp_dir)
            correct = write_pdf(root, "contract.pdf", "Contract and obligations")
            wrong = write_pdf(root, "change.pdf", "Changes to an agreement")
            other = write_pdf(root, "other.pdf", "Meeting minutes")
            manifest = root / "manifest.csv"
            with manifest.open("w", encoding="utf-8", newline="") as file:
                writer = csv.DictWriter(file, fieldnames=["text_sha256", "label"])
                writer.writeheader()
                for digest, label in (
                    (correct, "CONTRACT"),
                    (wrong, "AMENDMENT_CHANGE"),
                    (other, "OTHER"),
                ):
                    writer.writerow({"text_sha256": digest, "label": label})
            model = root / "confident_model.joblib"
            joblib.dump(AlwaysContractModel(), model)

            result = evaluate(root, manifest, model)

            self.assertEqual(1, result["wrong_accepted"])
            self.assertEqual(1, result["other_accepted"])
            self.assertEqual(2, result["unsafe_auto_accepted"])
            self.assertEqual(1, result["correct_auto_accepted"])
            self.assertEqual(
                1, result["confusion_matrix"]["AMENDMENT_CHANGE"]["CONTRACT"]
            )
            self.assertEqual(1, result["confusion_matrix"]["OTHER"]["CONTRACT"])


if __name__ == "__main__":
    unittest.main()
