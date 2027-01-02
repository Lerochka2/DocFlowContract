"""проверяет осторожное выявление форм вне четырёх классов модели."""

import unittest

from app.services.document_classifier import DocumentClassifier
from app.services.document_form_guard import detect_unsupported_form
from app.main import format_classification_result


class DocumentFormGuardTest(unittest.TestCase):
    def test_explicit_other_forms_are_flagged(self):
        examples = (
            (
                "УТВЕРЖДАЮ\nИ З В Е Щ Е Н И Е\nо проведении запроса котировок",
                "извещение",
            ),
            ("Форма № 2. Заявка на участие в аукционе\nПо закупке услуг", "заявка"),
            (
                "1. Общие положения\nНастоящее положение регулирует работу отдела",
                "положение",
            ),
            (
                "Министерство\nПРИКАЗ\nОб утверждении форм договоров\nПРИКАЗЫВАЮ:",
                "приказ",
            ),
            ("Приложение № 1 к договору\nАкт сдачи-приемки оказанных услуг", "акт"),
            ("Приложение № 6\nФорма\nУВЕДОМЛЕНИЕ\nо возврате выплаты", "уведомление"),
        )
        for text, name in examples:
            with self.subTest(name=name):
                found = detect_unsupported_form(text)
                self.assertIsNotNone(found)
                self.assertIn(name, found["form"].lower())

    def test_references_to_other_forms_do_not_change_document_type(self):
        examples = (
            "Договор поставки. Стороны согласовали цену. Акт сдачи-приемки составляют после поставки.",
            "Дополнительное соглашение к договору. Стороны изменили цену. Приказ руководителя приложен отдельно.",
            "Приложение № 1 к договору. Спецификация товаров. Основание: положение о закупках.",
            "Договор оказания услуг. Исполнитель направляет уведомление о возврате аванса при расторжении.",
            "Приложение к приказу № 8. ДОГОВОР оказания услуг. Заказчик оплачивает работы.",
            "Соглашение сторон. В приложении приведена заявка на участие в аукционе как образец.",
        )
        for text in examples:
            with self.subTest(text=text[:35]):
                self.assertIsNone(detect_unsupported_form(text))

    def test_other_has_no_probability_and_requires_manual_review(self):
        result = DocumentClassifier().classify(
            "Приложение № 1 к договору\nАкт сдачи-приемки оказанных услуг\n"
            "Исполнитель оказал услуги по договору, заказчик принял их."
        )
        self.assertEqual("OTHER", result["document_type"])
        self.assertIsNone(result["confidence"])
        self.assertTrue(result["review_required"])
        self.assertEqual("document_form_guard", result["explanation"]["method"])
        self.assertEqual(4, len(result["probabilities"]))
        formatted = format_classification_result(result)
        self.assertIsNone(formatted["confidence"])
        self.assertIsNone(formatted["documentType"])
        self.assertFalse(formatted["classificationAccepted"])
        self.assertTrue(formatted["reviewRequired"])


if __name__ == "__main__":
    unittest.main()
