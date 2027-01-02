"""проверяет воспроизводимость и честный подсчёт внешней PDF-оценки."""

import hashlib
import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

import pymupdf

from scripts.public_classifier_evaluation import (
    build_case_pdfs,
    load_corpus,
    perturb_text,
    summarize,
)


class PublicClassifierEvaluationTest(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.addCleanup(self.temporary.cleanup)
        self.root = Path(self.temporary.name)
        (self.root / "sources").mkdir()
        with pymupdf.open() as pdf:
            for title in ("CONTRACT PAGE", "APPENDIX PAGE"):
                page = pdf.new_page()
                page.insert_text((40, 40), title, fontname="helv")
            self.source_bytes = pdf.tobytes()
        (self.root / "sources" / "sample.pdf").write_bytes(self.source_bytes)
        self.corpus = {
            "sources": [
                {
                    "id": "sample",
                    "filename": "sample.pdf",
                    "publisher": "проверка",
                    "url": "https://example.org/sample.pdf",
                    "sha256": hashlib.sha256(self.source_bytes).hexdigest(),
                }
            ],
            "cases": [
                {
                    "id": "sample_appendix",
                    "source": "sample",
                    "pages": [2, 2],
                    "label": "APPENDIX",
                    "form": "образец",
                }
            ],
        }

    def test_load_corpus_and_extract_only_selected_page(self):
        manifest = self.root / "corpus.json"
        manifest.write_text(json.dumps(self.corpus), encoding="utf-8")
        loaded = load_corpus(manifest)
        cases = build_case_pdfs(loaded, self.root)

        self.assertEqual(1, len(cases))
        with pymupdf.open(cases[0]["pdf_path"]) as pdf:
            self.assertEqual(1, len(pdf))
            self.assertIn("APPENDIX", pdf[0].get_text())
            self.assertNotIn("CONTRACT", pdf[0].get_text())

    def test_source_hash_mismatch_stops_evaluation(self):
        (self.root / "sources" / "sample.pdf").write_bytes(b"changed")
        with self.assertRaisesRegex(ValueError, "SHA-256"):
            build_case_pdfs(self.corpus, self.root)

    def test_new_corpus_rejects_reused_reference_pdf(self):
        candidate = self.root / "candidate.json"
        reference = self.root / "reference.json"
        candidate.write_text(json.dumps(self.corpus), encoding="utf-8")
        old = json.loads(json.dumps(self.corpus))
        old["sources"][0]["url"] = "https://elsewhere.example/renamed.pdf"
        reference.write_text(json.dumps(old), encoding="utf-8")

        command = [
            sys.executable,
            "-m",
            "scripts.public_classifier_evaluation",
            "--corpus",
            str(candidate),
            "--root",
            str(self.root),
            "--exclude-corpus",
            str(reference),
            "--prepare-only",
        ]
        result = subprocess.run(command, capture_output=True, text=True)
        self.assertNotEqual(0, result.returncode)
        self.assertIn("overlaps reference", result.stderr)

        old["sources"][0]["sha256"] = "a" * 64
        old["sources"][0]["url"] = self.corpus["sources"][0]["url"]
        reference.write_text(json.dumps(old), encoding="utf-8")
        result = subprocess.run(command, capture_output=True, text=True)
        self.assertNotEqual(0, result.returncode)
        self.assertIn("overlaps reference", result.stderr)

        old["sources"][0]["url"] = "https://elsewhere.example/renamed.pdf"
        reference.write_text(json.dumps(old), encoding="utf-8")
        result = subprocess.run(command, capture_output=True, text=True)
        self.assertEqual(0, result.returncode, result.stderr)

    def test_repeated_preparation_reuses_equivalent_pdf(self):
        first = build_case_pdfs(self.corpus, self.root)[0]
        second = build_case_pdfs(self.corpus, self.root)[0]
        self.assertEqual(first["pdf_sha256"], second["pdf_sha256"])

    def test_modified_case_pdf_is_rejected(self):
        case = build_case_pdfs(self.corpus, self.root)[0]
        with pymupdf.open() as pdf:
            page = pdf.new_page()
            page.insert_text((40, 40), "WRONG PAGE")
            case["pdf_path"].write_bytes(pdf.tobytes())
        with self.assertRaisesRegex(ValueError, "differs"):
            build_case_pdfs(self.corpus, self.root)

    def test_robustness_changes_are_reproducible_and_keep_words(self):
        text = (
            "Договор № 123 от 12.03.2025. Стороны продлили срок действия договора. " * 8
        )
        self.assertEqual(
            perturb_text(text, "numbers", "a"), perturb_text(text, "numbers", "b")
        )
        self.assertNotIn("123", perturb_text(text, "numbers", "a"))
        noisy = perturb_text(text, "ocr_noise", "a")
        self.assertEqual(noisy, perturb_text(text, "ocr_noise", "a"))
        self.assertNotEqual(text, noisy)
        self.assertIn("договор", noisy.casefold())

    def test_manifest_rejects_unsafe_filename_and_duplicate_case(self):
        manifest = self.root / "corpus.json"
        self.corpus["sources"][0]["filename"] = "../outside.pdf"
        manifest.write_text(json.dumps(self.corpus), encoding="utf-8")
        with self.assertRaises(ValueError):
            load_corpus(manifest)

        self.corpus["sources"][0]["filename"] = "sample.pdf"
        self.corpus["cases"].append(dict(self.corpus["cases"][0]))
        manifest.write_text(json.dumps(self.corpus), encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "duplicate"):
            load_corpus(manifest)

    def test_summary_counts_unknown_auto_acceptance_as_unsafe(self):
        rows = [
            {
                "expected": "CONTRACT",
                "predicted": "CONTRACT",
                "review_required": True,
                "status": "ok",
                "publisher": "a",
            },
            {
                "expected": "AMENDMENT_PROLONGATION",
                "predicted": "AMENDMENT_CHANGE",
                "review_required": False,
                "status": "ok",
                "publisher": "b",
            },
            {
                "expected": "OTHER",
                "predicted": "CONTRACT",
                "review_required": False,
                "status": "ok",
                "publisher": "c",
            },
            {
                "expected": "APPENDIX",
                "predicted": None,
                "review_required": True,
                "status": "incomplete_text",
                "publisher": "d",
            },
        ]

        result = summarize(rows)

        self.assertEqual(4, result["total_cases"])
        self.assertEqual(1, result["incomplete_text"])
        self.assertEqual(2, result["known_total"])
        self.assertEqual(1, result["known_correct"])
        self.assertEqual(2, result["unsafe_auto_accepted"])
        self.assertEqual(1, result["other_accepted"])
        self.assertEqual(0, result["per_class"]["APPENDIX"]["support"])

    def test_threshold_sensitivity_counts_known_and_unknown_errors(self):
        rows = [
            {
                "expected": "CONTRACT",
                "predicted": "CONTRACT",
                "confidence": 0.65,
                "status": "ok",
                "review_required": True,
                "publisher": "a",
            },
            {
                "expected": "OTHER",
                "predicted": "CONTRACT",
                "confidence": 0.55,
                "status": "ok",
                "review_required": True,
                "publisher": "b",
            },
        ]
        result = summarize(rows)
        self.assertEqual(1, result["threshold_sensitivity"]["0.60"]["accepted"])
        self.assertEqual(0, result["threshold_sensitivity"]["0.60"]["wrong_accepted"])
        self.assertEqual(2, result["threshold_sensitivity"]["0.50"]["accepted"])
        self.assertEqual(1, result["threshold_sensitivity"]["0.50"]["wrong_accepted"])


if __name__ == "__main__":
    unittest.main()
