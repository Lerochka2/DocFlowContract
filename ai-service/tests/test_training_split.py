"""проверяет независимость семейств шаблонов при оценке модели."""

import unittest

from scripts.train_model import split_by_family


class TrainingSplitTest(unittest.TestCase):
    """проверяет, что похожие тексты не переходят между частями выборки."""

    def test_each_family_stays_on_one_side_and_all_classes_remain(self):
        labels = [label for label in ("CONTRACT", "APPENDIX", "AMENDMENT_CHANGE", "AMENDMENT_PROLONGATION") for _ in range(6)]
        families = [family for label in ("CONTRACT", "APPENDIX", "AMENDMENT_CHANGE", "AMENDMENT_PROLONGATION") for family in (f"{label}_a", f"{label}_a", f"{label}_b", f"{label}_b", f"{label}_c", f"{label}_c")]

        train, test = split_by_family(labels, families)

        self.assertFalse({families[i] for i in train} & {families[i] for i in test})
        self.assertEqual(set(labels), {labels[i] for i in train})
        self.assertEqual(set(labels), {labels[i] for i in test})


if __name__ == "__main__":
    unittest.main()
