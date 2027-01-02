"""проверяет метаданные модели и состав сравниваемых алгоритмов."""

import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from scripts.classifier_research import candidate_pipelines
from scripts.verify_model_artifact import verify


class ModelArtifactTest(unittest.TestCase):
    def test_committed_model_matches_dataset_and_training_configuration(self):
        verify()

    def test_changed_model_is_rejected(self):
        with tempfile.TemporaryDirectory() as directory:
            changed = Path(directory) / "changed.joblib"
            changed.write_bytes(b"different model")
            with patch("scripts.verify_model_artifact.MODEL", changed):
                with self.assertRaisesRegex(ValueError, "Контрольная сумма"):
                    verify()

    def test_research_compares_distinct_model_families_without_replacing_production(
        self,
    ):
        candidates = candidate_pipelines()
        self.assertIn("word_v4", candidates)
        self.assertIn("word_multinomial_nb", candidates)
        self.assertIn("word_complement_nb", candidates)
        self.assertEqual(
            "LogisticRegression", type(candidates["word_v4"]["classifier"]).__name__
        )


if __name__ == "__main__":
    unittest.main()
