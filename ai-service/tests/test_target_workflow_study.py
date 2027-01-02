"""проверяет протокол оценки новых обезличенных PDF и честность подсчёта времени."""

import csv
import hashlib
import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import pymupdf

from scripts.target_workflow_study import (
    evaluate,
    load_manifest,
    prepare_manifest,
    require_external_study_path,
    summarize_results,
)


class TargetWorkflowStudyTest(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.addCleanup(self.temporary.cleanup)
        self.root = Path(self.temporary.name)
        self.pdf_root = self.root / "pdf"
        self.pdf_root.mkdir()
        self.manifest = self.root / "study.csv"
        with pymupdf.open() as pdf:
            page = pdf.new_page()
            page.insert_text((40, 40), "Contract for services")
            self.pdf_bytes = pdf.tobytes()
        (self.pdf_root / "sample.pdf").write_bytes(self.pdf_bytes)

    def _update_row(self, **changes):
        with self.manifest.open(encoding="utf-8-sig", newline="") as stream:
            reader = csv.DictReader(stream)
            fields = reader.fieldnames
            rows = list(reader)
        rows[0].update(changes)
        with self.manifest.open("w", encoding="utf-8-sig", newline="") as stream:
            writer = csv.DictWriter(stream, fieldnames=fields)
            writer.writeheader()
            writer.writerows(rows)

    def test_prepare_records_hash_but_requires_human_confirmation(self):
        prepare_manifest(self.pdf_root, self.manifest)
        with self.manifest.open(encoding="utf-8-sig", newline="") as stream:
            row = next(csv.DictReader(stream))
        self.assertEqual("sample.pdf", row["pdf_filename"])
        self.assertEqual(hashlib.sha256(self.pdf_bytes).hexdigest(), row["pdf_sha256"])
        self.assertEqual("", row["anonymized"])
        with self.assertRaisesRegex(ValueError, "anonymized"):
            load_manifest(self.manifest, self.pdf_root)

    def test_invalid_pdf_does_not_leave_partial_manifest(self):
        (self.pdf_root / "invalid.pdf").write_bytes(b"not a pdf")
        with self.assertRaisesRegex(ValueError, "Invalid or oversized PDF"):
            prepare_manifest(self.pdf_root, self.manifest)
        self.assertFalse(self.manifest.exists())

    def test_changed_pdf_and_path_escape_are_rejected(self):
        prepare_manifest(self.pdf_root, self.manifest)
        self._update_row(anonymized="yes", source_group="org_1")
        (self.pdf_root / "sample.pdf").write_bytes(self.pdf_bytes + b"changed")
        with self.assertRaisesRegex(ValueError, "SHA-256"):
            load_manifest(self.manifest, self.pdf_root)
        self._update_row(pdf_filename="../outside.pdf")
        with self.assertRaisesRegex(ValueError, "filename"):
            load_manifest(self.manifest, self.pdf_root)

    def test_disagreement_and_unpaired_time_cannot_claim_accuracy_or_savings(self):
        rows = [
            {
                "case_id": "case_001",
                "expected": None,
                "label_status": "disagreement",
                "predicted": "CONTRACT",
                "accepted": True,
                "status": "ok",
                "manual_seconds": 100.0,
                "assisted_seconds": 50.0,
                "manual_reviewer": "a",
                "assisted_reviewer": "b",
                "processing_ms": 14.0,
                "ocr_used": False,
            }
        ]
        summary = summarize_results(rows)
        self.assertEqual(0, summary["labelled_total"])
        self.assertEqual(1, summary["label_disagreements"])
        self.assertEqual(0, summary["paired_time_cases"])
        self.assertIsNone(summary["mean_saved_seconds_per_case"])

    def test_wrong_other_auto_acceptance_and_negative_savings_are_visible(self):
        rows = [
            {
                "case_id": "case_001",
                "expected": "OTHER",
                "label_status": "agreed",
                "predicted": "CONTRACT",
                "accepted": True,
                "status": "ok",
                "manual_seconds": 50.0,
                "assisted_seconds": 65.0,
                "manual_reviewer": "a",
                "assisted_reviewer": "b",
                "processing_ms": 12.0,
                "ocr_used": False,
            }
        ]
        summary = summarize_results(rows, monthly_volume=100, hourly_cost_byn=15)
        self.assertEqual(1, summary["unsafe_auto_accepted"])
        self.assertEqual(-15.0, summary["mean_saved_seconds_per_case"])
        self.assertEqual(-6.25, summary["gross_monthly_effect_byn"])

    def test_real_pdf_pipeline_returns_no_document_text_or_filename(self):
        prepare_manifest(self.pdf_root, self.manifest)
        self._update_row(
            anonymized="yes",
            source_group="org_1",
            label_1="CONTRACT",
            label_2="CONTRACT",
            label_reviewer_1="a",
            label_reviewer_2="b",
            manual_seconds="120",
            assisted_seconds="90",
            manual_reviewer="a",
            assisted_reviewer="b",
        )
        result = evaluate(self.pdf_root, self.manifest)
        self.assertEqual(1, result["summary"]["labelled_total"])
        self.assertEqual(1, result["summary"]["paired_time_cases"])
        self.assertGreaterEqual(result["cases"][0]["processing_ms"], 0)
        serialized = json.dumps(result)
        self.assertNotIn("sample.pdf", serialized)
        self.assertNotIn("Contract for services", serialized)

    def test_single_reviewer_cannot_supply_both_reference_labels(self):
        prepare_manifest(self.pdf_root, self.manifest)
        self._update_row(
            anonymized="yes",
            source_group="org_1",
            label_1="CONTRACT",
            label_2="CONTRACT",
            label_reviewer_1="a",
            label_reviewer_2="a",
        )
        with self.assertRaisesRegex(ValueError, "independent label reviewers"):
            load_manifest(self.manifest, self.pdf_root)

    def test_duplicate_pdf_cannot_inflate_test_set(self):
        (self.pdf_root / "copy.pdf").write_bytes(self.pdf_bytes)
        prepare_manifest(self.pdf_root, self.manifest)
        with self.manifest.open(encoding="utf-8-sig", newline="") as stream:
            reader = csv.DictReader(stream)
            fields, rows = reader.fieldnames, list(reader)
        for row in rows:
            row.update(anonymized="yes", source_group="org_1")
        with self.manifest.open("w", encoding="utf-8-sig", newline="") as stream:
            writer = csv.DictWriter(stream, fieldnames=fields)
            writer.writeheader()
            writer.writerows(rows)
        with self.assertRaisesRegex(ValueError, "Duplicate PDF"):
            load_manifest(self.manifest, self.pdf_root)

    def test_new_public_probe_cannot_be_reused_as_target_workflow(self):
        fake_project = self.root / "project"
        fake_project.mkdir()
        public_root = self.root / "DocFlow_public_eval_belarus_2026-12-22" / "sources"
        public_root.mkdir(parents=True)
        (public_root / "published.pdf").write_bytes(self.pdf_bytes)
        prepare_manifest(self.pdf_root, self.manifest)
        self._update_row(anonymized="yes", source_group="org_1")
        with patch("scripts.target_workflow_study.PROJECT_ROOT", fake_project):
            with self.assertRaisesRegex(ValueError, "Previously used"):
                load_manifest(self.manifest, self.pdf_root)

    def test_private_study_files_must_stay_outside_git_project(self):
        project_root = Path(__file__).resolve().parents[1]
        with self.assertRaisesRegex(ValueError, "outside project"):
            require_external_study_path(project_root / "private.csv")
        require_external_study_path(self.manifest)

    def test_broken_pdf_is_reported_not_silently_dropped(self):
        (self.pdf_root / "sample.pdf").write_bytes(b"%PDF-1.4\ncorrupt")
        prepare_manifest(self.pdf_root, self.manifest)
        self._update_row(
            anonymized="yes",
            source_group="org_1",
            label_1="CONTRACT",
            label_2="CONTRACT",
            label_reviewer_1="a",
            label_reviewer_2="b",
        )
        result = evaluate(self.pdf_root, self.manifest)
        self.assertEqual(1, result["summary"]["total_cases"])
        self.assertEqual(1, result["summary"]["incomplete_text"])
        self.assertEqual(0, result["summary"]["known_total"])
        self.assertEqual(1, result["summary"]["known_end_to_end_total"])
        self.assertEqual(0, result["summary"]["per_class"]["CONTRACT"]["recall"])
        self.assertEqual(
            1,
            result["summary"]["by_source_group"]["org_1"]["known_end_to_end_total"],
        )
        self.assertEqual("processing_error", result["cases"][0]["status"])

    def test_ai_failure_still_counts_in_human_time_comparison(self):
        rows = [
            {
                "case_id": "case_001",
                "expected": "CONTRACT",
                "label_status": "agreed",
                "predicted": None,
                "accepted": False,
                "status": "processing_error",
                "manual_seconds": 60.0,
                "assisted_seconds": 120.0,
                "manual_reviewer": "a",
                "assisted_reviewer": "b",
                "processing_ms": 2.0,
                "ocr_used": False,
            }
        ]
        summary = summarize_results(rows)
        self.assertEqual(0, summary["known_total"])
        self.assertEqual(1, summary["paired_time_cases"])
        self.assertEqual(-60.0, summary["mean_saved_seconds_per_case"])

    def test_small_perfect_sample_keeps_wide_uncertainty_and_source_split(self):
        rows = [
            {
                "case_id": "one",
                "source_group": "office_a",
                "expected": "CONTRACT",
                "label_status": "agreed",
                "predicted": "CONTRACT",
                "accepted": True,
                "status": "ok",
                "manual_seconds": None,
                "assisted_seconds": None,
                "manual_reviewer": "",
                "assisted_reviewer": "",
                "processing_ms": 5.0,
            },
            {
                "case_id": "two",
                "source_group": "office_b",
                "expected": "OTHER",
                "label_status": "agreed",
                "predicted": "APPENDIX",
                "accepted": True,
                "status": "ok",
                "manual_seconds": None,
                "assisted_seconds": None,
                "manual_reviewer": "",
                "assisted_reviewer": "",
                "processing_ms": 5.0,
            },
        ]
        summary = summarize_results(rows)
        self.assertEqual(1, summary["known_correct"])
        self.assertLess(summary["known_accuracy_interval_95"]["low"], 0.5)
        self.assertEqual(1, summary["unsafe_auto_accepted"])
        self.assertGreater(summary["unsafe_auto_acceptance_interval_95"]["high"], 0.5)
        self.assertEqual(
            1, summary["by_source_group"]["office_b"]["unsafe_auto_accepted"]
        )
        self.assertEqual(
            0, summary["by_source_group"]["office_a"]["unsafe_auto_accepted"]
        )

    def test_missing_labels_do_not_shrink_uncertainty_or_fake_accuracy(self):
        rows = [
            {
                "case_id": "one",
                "source_group": "office_a",
                "expected": None,
                "label_status": "missing",
                "predicted": "CONTRACT",
                "accepted": False,
                "status": "ok",
                "manual_seconds": None,
                "assisted_seconds": None,
                "manual_reviewer": "",
                "assisted_reviewer": "",
                "processing_ms": 5.0,
            }
        ]
        summary = summarize_results(rows)
        self.assertIsNone(summary["known_accuracy_interval_95"])
        self.assertIsNone(summary["unsafe_auto_acceptance_interval_95"])
        self.assertEqual(0, summary["by_source_group"]["office_a"]["labelled_total"])

    def test_per_class_safety_is_reported_separately_from_overall_accuracy(self):
        def case(case_id, expected, predicted, accepted):
            return {
                "case_id": case_id,
                "source_group": "office_a",
                "expected": expected,
                "label_status": "agreed",
                "predicted": predicted,
                "accepted": accepted,
                "status": "ok",
                "manual_seconds": None,
                "assisted_seconds": None,
                "manual_reviewer": "",
                "assisted_reviewer": "",
                "processing_ms": 5.0,
            }

        rows = [
            case("one", "CONTRACT", "CONTRACT", True),
            case("two", "CONTRACT", "APPENDIX", True),
            case("three", "OTHER", "CONTRACT", True),
        ]
        summary = summarize_results(rows)
        contract = summary["per_class"]["CONTRACT"]
        self.assertEqual(2, contract["support"])
        self.assertEqual(2, contract["auto_accepted"])
        self.assertEqual(1, contract["unsafe_auto_accepted"])
        self.assertLess(contract["recall_interval_95"]["low"], 0.5)
        self.assertGreater(contract["unsafe_auto_acceptance_interval_95"]["high"], 0.5)
        self.assertEqual(1, summary["other_auto_accepted"])
        self.assertEqual(1, summary["other_unsafe_auto_accepted"])
        self.assertEqual(1, summary["per_class"]["OTHER"]["support"])
        self.assertEqual(0, summary["per_class"]["OTHER"]["recall"])
        self.assertEqual(0, summary["per_class"]["APPENDIX"]["support"])
        self.assertIsNone(summary["per_class"]["APPENDIX"]["recall_interval_95"])

    def test_ocr_quality_warning_prevents_auto_acceptance_in_study(self):
        prepare_manifest(self.pdf_root, self.manifest)
        self._update_row(
            anonymized="yes",
            source_group="org_1",
            label_1="CONTRACT",
            label_2="CONTRACT",
            label_reviewer_1="a",
            label_reviewer_2="b",
        )
        extraction = {
            "text": "договор " + "а" * 35,
            "has_text": True,
            "requires_ocr": False,
            "ocr_used": True,
            "page_count": 1,
        }
        classification = {
            "document_type": "CONTRACT",
            "confidence": 0.99,
            "review_required": False,
        }
        with patch("scripts.target_workflow_study.PdfTextExtractor") as extractor_class:
            with patch(
                "scripts.target_workflow_study.DocumentClassifier"
            ) as classifier_class:
                extractor_class.return_value.extract.return_value = extraction
                classifier_class.return_value.classify.return_value = classification
                result = evaluate(self.pdf_root, self.manifest)
        self.assertFalse(result["cases"][0]["accepted"])
        self.assertEqual(0, result["summary"]["auto_accepted"])


if __name__ == "__main__":
    unittest.main()
