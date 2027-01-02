"""проверяет, что объяснение использует признаки сохранённой модели и текст документа."""

import unittest

from app.services.document_classifier import DocumentClassifier


class ClassifierExplanationTest(unittest.TestCase):
    """проверяет локальные вклады признаков в решение классификатора."""

    def test_evidence_is_present_in_text_and_has_signed_margin_contribution(self):
        text = (
            "Дополнительное соглашение к договору поставки. "
            "Стороны изменили цену товара и порядок оплаты. "
            "Срок действия договора остаётся прежним."
        )
        result = DocumentClassifier().classify(text)
        explanation = result["explanation"]

        self.assertEqual("tfidf_logreg_margin", explanation["method"])
        self.assertNotEqual(result["document_type"], explanation["compared_with"])
        self.assertTrue(explanation["supporting"])
        self.assertLessEqual(len(explanation["supporting"]), 5)
        for evidence in explanation["supporting"]:
            self.assertGreater(evidence["contribution"], 0)
            self.assertIn(evidence["excerpt"], text)
            self.assertIn(evidence["match"], evidence["excerpt"])
            self.assertIn(evidence["match"].lower(), text.lower())
        for evidence in explanation["opposing"]:
            self.assertLess(evidence["contribution"], 0)
            self.assertIn(evidence["excerpt"], text)

    def test_http_format_keeps_explanation_without_changing_prediction(self):
        from app.main import format_classification_result

        result = DocumentClassifier().classify(
            "Договор оказания услуг. Исполнитель выполняет работы, заказчик оплачивает услуги."
        )
        formatted = format_classification_result(result)

        self.assertEqual(result["document_type"], formatted["predictedType"])
        self.assertEqual(result["explanation"], formatted["explanation"])

    def test_unsupported_prediction_requires_review_even_if_confident(self):
        from app.main import format_classification_result

        formatted = format_classification_result(
            {
                "document_type": "OTHER",
                "confidence": 0.99,
                "model_version": "future-model",
                "probabilities": {"OTHER": 0.99},
                "explanation": {},
            }
        )

        self.assertEqual("OTHER", formatted["predictedType"])
        self.assertIsNone(formatted["documentType"])
        self.assertFalse(formatted["classificationAccepted"])
        self.assertTrue(formatted["reviewRequired"])

    def test_evidence_points_to_complete_word_instead_of_substring(self):
        text = "договорный договор"
        explanation = DocumentClassifier().classify(text)["explanation"]
        evidence = next(
            item
            for item in explanation["supporting"] + explanation["opposing"]
            if item["term"] == "договор"
        )

        self.assertEqual("договорный ", evidence["before"])
        self.assertEqual("договор", evidence["match"])

    def test_bigram_evidence_survives_ignored_number_between_words(self):
        text = "Договор № 1 поставки"
        explanation = DocumentClassifier().classify(text)["explanation"]
        evidence = next(
            item
            for item in explanation["supporting"] + explanation["opposing"]
            if item["term"] == "договор поставки"
        )

        self.assertEqual(text, evidence["match"])


if __name__ == "__main__":
    unittest.main()
