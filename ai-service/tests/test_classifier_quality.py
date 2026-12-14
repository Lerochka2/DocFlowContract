"""проверяет модель на примерах вне шаблонов обучающего набора."""

import unittest

from app.services.document_classifier import DocumentClassifier


class ClassifierQualityTest(unittest.TestCase):
    """проверяет качество классификации на контрольных примерах."""
    def test_term_only_without_prolongation_word(self):
        text = (
            "Соглашение сторон к договору обслуживания № 41. "
            "Пункт 9.1 о сроке действия изложить в новой редакции: "
            "договор действует до 31 декабря 2028 года. "
            "Все прочие положения сохраняются."
        )
        self.assertEqual(
            "AMENDMENT_PROLONGATION",
            DocumentClassifier().classify(text)["document_type"],
        )

    def test_term_and_price_change_is_not_pure_prolongation(self):
        text = (
            "Соглашение сторон к договору обслуживания № 42. "
            "Пункт 9.1 о сроке действия изложить в новой редакции: "
            "договор действует до 31 декабря 2028 года. "
            "Пункт 4.2 о цене изложить в новой редакции: "
            "стоимость услуг составляет 23000 рублей."
        )
        self.assertEqual(
            "AMENDMENT_CHANGE",
            DocumentClassifier().classify(text)["document_type"],
        )

    def test_specification_without_appendix_heading(self):
        text = (
            "Спецификация к договору поставки № 31. "
            "Таблица поставки: наименование товара, единица измерения, "
            "количество, цена за единицу, общая стоимость, дата поставки. "
            "Позиция 1: сканер, 2 штуки, 600 рублей."
        )
        self.assertEqual(
            "APPENDIX",
            DocumentClassifier().classify(text)["document_type"],
        )

    def test_contract_with_auto_renewal_clause(self):
        text = (
            "Договор оказания услуг № 12. Исполнитель оказывает услуги "
            "сопровождения, заказчик оплачивает их. Цена и порядок "
            "расчетов согласованы сторонами. При отсутствии возражений "
            "договор автоматически продлевается на следующий год."
        )
        self.assertEqual(
            "CONTRACT",
            DocumentClassifier().classify(text)["document_type"],
        )

    def test_change_to_specification_is_an_amendment(self):
        text = (
            "Соглашение к договору поставки № 51. Стороны решили "
            "заменить приложение 1: спецификацию товаров изложить в "
            "новой редакции. Изменены ассортимент и количество. "
            "Прежняя спецификация утрачивает силу."
        )
        self.assertEqual(
            "AMENDMENT_CHANGE",
            DocumentClassifier().classify(text)["document_type"],
        )

    def test_subject_change_with_ambiguous_title(self):
        text = (
            "Протокол согласования новых условий к договору № 52. "
            "Стороны договорились дополнить предмет договора услугой "
            "настройки рабочих станций. Пункт 1.1 изложить в новой "
            "редакции. Иные положения сохраняются."
        )
        self.assertEqual(
            "AMENDMENT_CHANGE",
            DocumentClassifier().classify(text)["document_type"],
        )

    def test_change_agreement_with_contract_vocabulary(self):
        text = (
            "Дополнительное соглашение № 15 к договору оказания услуг. "
            "Стороны согласовали изменение цены договора и порядка оплаты. "
            "Договор, заключенный между сторонами, действует в остальной "
            "части без изменений. Объем услуг уточняется в приложении. "
            "Новая цена составляет 25000 рублей. "
            "Стороны подписали документ."
        )

        result = DocumentClassifier().classify(text)

        self.assertEqual("AMENDMENT_CHANGE", result["document_type"])

    def test_unrelated_office_note_requires_review(self):
        text = (
            "СЛУЖЕБНАЯ ЗАПИСКА. Прошу предоставить доступ к корпоративной "
            "системе и согласовать учетную запись сотрудника. Руководитель "
            "отдела визирует заявку, администратор создает пользователя."
        )

        result = DocumentClassifier().classify(text)

        self.assertTrue(result["review_required"])

    def test_model_version_identifies_the_retrained_dataset(self):
        text = "Договор поставки № 1. Поставщик передает товар, покупатель оплачивает его."
        self.assertEqual("tfidf-logreg-v3", DocumentClassifier().classify(text)["model_version"])


if __name__ == "__main__":
    unittest.main()
