"""проверяет независимость семейств шаблонов при оценке модели."""

import unittest

from scripts.train_model import split_by_family


class TrainingSplitTest(unittest.TestCase):
    """проверяет, что похожие тексты не переходят между частями выборки."""

    def test_each_family_stays_on_one_side_and_all_classes_remain(self):
        labels = [
            label
            for label in (
                "CONTRACT",
                "APPENDIX",
                "AMENDMENT_CHANGE",
                "AMENDMENT_PROLONGATION",
            )
            for _ in range(6)
        ]
        families = [
            family
            for label in (
                "CONTRACT",
                "APPENDIX",
                "AMENDMENT_CHANGE",
                "AMENDMENT_PROLONGATION",
            )
            for family in (
                f"{label}_a",
                f"{label}_a",
                f"{label}_b",
                f"{label}_b",
                f"{label}_c",
                f"{label}_c",
            )
        ]

        train, test = split_by_family(labels, families)

        self.assertFalse({families[i] for i in train} & {families[i] for i in test})
        self.assertEqual(set(labels), {labels[i] for i in train})
        self.assertEqual(set(labels), {labels[i] for i in test})

    def test_grouped_cross_validation_keeps_prolongation_recall(self):
        from scripts.train_model import grouped_cross_validation, load_dataset

        texts, labels, families = load_dataset()
        result = grouped_cross_validation(texts, labels, families)

        self.assertEqual(len(texts), result["samples"])
        self.assertGreaterEqual(result["prolongation_recall"], 0.70)
        self.assertGreaterEqual(result["macro_f1"], 0.85)
        self.assertEqual(0, result["wrong_accepted"])

    def test_prolongation_dates_follow_the_training_contract_years(self):
        from scripts.generate_dataset import future_date

        self.assertTrue(all(int(future_date()[-4:]) > 2026 for _ in range(100)))


if __name__ == "__main__":
    unittest.main()
