"""проверяет безопасную подготовку обратной связи и замену версии модели."""

import csv
import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from scripts.model_lifecycle import (
    activate_candidate,
    compare_models,
    ensure_disjoint,
    load_reviewed_feedback,
    ReviewSample,
    redact_sensitive,
    rollback_model,
)
from app.services.document_classifier import resolve_model_location


class FixedModel:
    classes_ = ["AMENDMENT_CHANGE", "AMENDMENT_PROLONGATION", "APPENDIX", "CONTRACT"]

    def __init__(self, answers):
        self.answers = answers

    def predict_proba(self, texts):
        return [self.answers[text] for text in texts]


class ModelLifecycleTest(unittest.TestCase):
    def test_redaction_masks_common_identifiers_and_requires_human_review(self):
        text = "Почта anna@example.org, телефон +375 29 123-45-67, счёт BY12 3456 7890 1234 5678 9012 3456"
        redacted = redact_sensitive(text)
        self.assertNotIn("anna@example.org", redacted)
        self.assertNotIn("123-45-67", redacted)
        self.assertNotIn("BY12 3456", redacted)
        self.assertIn("[EMAIL]", redacted)

    def test_only_human_reviewed_feedback_with_unchanged_label_is_loaded(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            export = root / "feedback.json"
            export.write_text(
                json.dumps(
                    [
                        {
                            "id": 9,
                            "documentId": 42,
                            "predictedType": "CONTRACT",
                            "finalType": "APPENDIX",
                        }
                    ]
                ),
                encoding="utf-8",
            )
            review = root / "review.csv"
            self._write_csv(
                review,
                [
                    {
                        "feedback_id": "9",
                        "group_id": "company-template-a",
                        "label": "APPENDIX",
                        "text_redacted": "Приложение: перечень товаров и объём работ.",
                        "privacy_reviewed": "yes",
                    }
                ],
            )
            samples = load_reviewed_feedback(export, review)
            self.assertEqual("APPENDIX", samples[0].label)
            self.assertEqual("company-template-a", samples[0].group_id)
            self.assertEqual(9, samples[0].feedback_id)

            self._write_csv(
                review,
                [
                    {
                        "feedback_id": "9",
                        "group_id": "company-template-a",
                        "label": "CONTRACT",
                        "text_redacted": "Приложение: перечень товаров и объём работ.",
                        "privacy_reviewed": "yes",
                    }
                ],
            )
            with self.assertRaisesRegex(ValueError, "метка"):
                load_reviewed_feedback(export, review)
            self._write_csv(
                review,
                [
                    {
                        "feedback_id": "9",
                        "group_id": "company-template-a",
                        "label": "APPENDIX",
                        "text_redacted": "Приложение: перечень товаров и объём работ.",
                        "privacy_reviewed": "no",
                    }
                ],
            )
            with self.assertRaisesRegex(ValueError, "privacy_reviewed"):
                load_reviewed_feedback(export, review)

    def test_comparison_reports_classes_and_blocks_wrong_auto_acceptance(self):
        labels = [
            "CONTRACT",
            "APPENDIX",
            "AMENDMENT_CHANGE",
            "AMENDMENT_PROLONGATION",
            "OTHER",
        ]
        samples = [
            {"text": f"sample-{index}", "label": label, "group_id": f"group-{index}"}
            for index, label in enumerate(labels)
        ]
        base = FixedModel(
            {
                f"sample-{i}": [0.05, 0.05, 0.05, 0.85]
                if i == 0
                else (
                    [0.05, 0.05, 0.85, 0.05]
                    if i == 1
                    else (
                        [0.85, 0.05, 0.05, 0.05]
                        if i == 2
                        else (
                            [0.05, 0.85, 0.05, 0.05]
                            if i == 3
                            else [0.25, 0.25, 0.25, 0.25]
                        )
                    )
                )
                for i in range(5)
            }
        )
        candidate_answers = dict(base.answers)
        candidate_answers["sample-4"] = [0.05, 0.05, 0.05, 0.85]
        candidate = FixedModel(candidate_answers)
        result = compare_models(base, candidate, samples, min_per_class=1)
        self.assertEqual(1, result["candidate"]["unsafe_auto_accepted"])
        self.assertEqual(0, result["baseline"]["unsafe_auto_accepted"])
        self.assertFalse(result["eligible"])
        self.assertIn("OTHER", result["candidate"]["per_class"])
        self.assertIn("AMENDMENT_PROLONGATION", result["candidate"]["per_class"])

    def test_small_or_overlapping_control_set_cannot_pass(self):
        sample = ReviewSample(
            1,
            "shared-family",
            "CONTRACT",
            "Условия поставки по договору действуют весь год.",
        )
        with self.assertRaisesRegex(ValueError, "Семейства"):
            ensure_disjoint(
                [sample],
                [
                    ReviewSample(
                        None,
                        "shared-family",
                        "CONTRACT",
                        "Другой договор с таким же шаблоном и условиями.",
                    )
                ],
                [],
            )
        with self.assertRaisesRegex(ValueError, "текст"):
            ensure_disjoint(
                [sample],
                [
                    ReviewSample(
                        None,
                        "new-family",
                        "CONTRACT",
                        "Условия поставки по договору действуют весь год.",
                    )
                ],
                [],
            )
        only_one = [{"text": "sample-0", "label": "CONTRACT", "group_id": "one"}]
        model = FixedModel({"sample-0": [0.05, 0.05, 0.05, 0.85]})
        result = compare_models(model, model, only_one)
        self.assertFalse(result["eligible"])
        self.assertTrue(any("менее 10" in reason for reason in result["reasons"]))

    def test_activation_is_gated_and_rollback_restores_previous_model(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            models = root / "models"
            releases = models / "releases"
            releases.mkdir(parents=True)
            base = models / "document_classifier.joblib"
            base.write_bytes(b"baseline")
            candidate = releases / "candidate-1.joblib"
            candidate.write_bytes(b"candidate")
            evaluation = root / "evaluation.csv"
            evaluation.write_text("independent", encoding="utf-8")
            comparison = {
                "eligible": True,
                "reasons": [],
                "baseline": {"total": 50},
                "candidate": {"total": 50},
                "confidence_threshold": 0.8,
            }
            report = root / "report.json"
            report.write_text(
                json.dumps(
                    {
                        "eligible": False,
                        "candidate_version": "candidate-1",
                        "candidate_sha256": self._sha(candidate),
                        "evaluation_sha256": "abc",
                    }
                ),
                encoding="utf-8",
            )
            manifest = models / "active-model.json"
            audit = root / "audit.jsonl"
            with self.assertRaisesRegex(ValueError, "проверку"):
                activate_candidate(
                    report, candidate, manifest, audit, "reviewer", evaluation, base
                )
            self.assertFalse(manifest.exists())

            report.write_text(
                json.dumps(
                    {
                        **comparison,
                        "candidate_version": "candidate-1",
                        "candidate_sha256": self._sha(candidate),
                        "baseline_sha256": self._sha(base),
                        "baseline_version": "tfidf-logreg-v4",
                        "evaluation_sha256": self._sha(evaluation),
                        "min_per_class": 10,
                    }
                ),
                encoding="utf-8",
            )
            evaluation.write_text("changed after comparison", encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "Контрольная сумма выборки"):
                activate_candidate(
                    report, candidate, manifest, audit, "reviewer", evaluation, base
                )
            self.assertFalse(manifest.exists())
            evaluation.write_text("independent", encoding="utf-8")
            with (
                patch(
                    "scripts.model_lifecycle.load_independent_evaluation",
                    return_value=[],
                ),
                patch("scripts.model_lifecycle.joblib.load"),
                patch(
                    "scripts.model_lifecycle.compare_models", return_value=comparison
                ),
            ):
                with patch(
                    "scripts.model_lifecycle._audit", side_effect=OSError("disk full")
                ):
                    with self.assertRaisesRegex(OSError, "disk full"):
                        activate_candidate(
                            report,
                            candidate,
                            manifest,
                            audit,
                            "reviewer",
                            evaluation,
                            base,
                        )
                self.assertFalse(manifest.exists())
                activate_candidate(
                    report, candidate, manifest, audit, "reviewer", evaluation, base
                )
            self.assertEqual(
                "candidate-1", json.loads(manifest.read_text())["model_version"]
            )
            self.assertEqual((candidate, "candidate-1"), resolve_model_location(models))
            with patch(
                "scripts.model_lifecycle._audit", side_effect=OSError("disk full")
            ):
                with self.assertRaisesRegex(OSError, "disk full"):
                    rollback_model(manifest, audit, "reviewer")
            self.assertEqual(
                "candidate-1", json.loads(manifest.read_text())["model_version"]
            )
            rollback_model(manifest, audit, "reviewer")
            self.assertFalse(manifest.exists())
            self.assertEqual(2, len(audit.read_text(encoding="utf-8").splitlines()))

    def test_runtime_rejects_modified_candidate(self):
        with tempfile.TemporaryDirectory() as directory:
            models = Path(directory)
            releases = models / "releases"
            releases.mkdir()
            artifact = releases / "v5.joblib"
            artifact.write_bytes(b"original")
            (models / "active-model.json").write_text(
                json.dumps(
                    {
                        "model_version": "v5",
                        "model_path": "releases/v5.joblib",
                        "model_sha256": self._sha(artifact),
                    }
                ),
                encoding="utf-8",
            )
            artifact.write_bytes(b"tampered")
            with self.assertRaisesRegex(ValueError, "Контрольная сумма"):
                resolve_model_location(models)

    @staticmethod
    def _sha(path):
        import hashlib

        return hashlib.sha256(path.read_bytes()).hexdigest()

    @staticmethod
    def _write_csv(path, rows):
        with path.open("w", encoding="utf-8", newline="") as file:
            writer = csv.DictWriter(file, fieldnames=list(rows[0]))
            writer.writeheader()
            writer.writerows(rows)


if __name__ == "__main__":
    unittest.main()
