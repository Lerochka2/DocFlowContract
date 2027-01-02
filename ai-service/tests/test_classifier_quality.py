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

    def test_new_agreement_forms_separate_contract_term_from_delivery_deadline(self):
        cases = [
            (
                "Протокол согласования срока к договору № 71. Стороны "
                "подтвердили продолжение действия договора до 31 декабря "
                "2029 года вместо прежней даты окончания. Предмет и цена "
                "не пересматриваются.",
                "AMENDMENT_PROLONGATION",
            ),
            (
                "Соглашение к договору № 72. В пункте 11 заменить дату "
                "прекращения действия договора 31.12.2027 на 31.12.2029. "
                "Положения об оплате и объёме работ остаются прежними.",
                "AMENDMENT_PROLONGATION",
            ),
            (
                "Дополнительное соглашение к договору поставки № 73. "
                "Срок поставки оборудования перенести на 30 июня 2028 года. "
                "Срок действия самого договора не меняется.",
                "AMENDMENT_CHANGE",
            ),
            (
                "Дополнительное соглашение к договору № 74. Действие "
                "договора продлить до 31.12.2029, а цену услуг увеличить "
                "до 42000 рублей. Остальные условия не изменяются.",
                "AMENDMENT_CHANGE",
            ),
        ]
        classifier = DocumentClassifier()
        for text, expected in cases:
            with self.subTest(expected=expected, text=text[:35]):
                self.assertEqual(expected, classifier.classify(text)["document_type"])

    def test_related_but_non_contract_documents_require_review(self):
        examples = [
            "Служебная записка юристу. Прошу проверить проект соглашения о "
            "продлении договора; стороны документ ещё не подписали.",
            "Счёт на оплату № 17 по договору поставки. К оплате 5000 рублей. "
            "Этот счёт не устанавливает и не изменяет условия договора.",
            "Акт выполненных работ по договору № 81. Исполнитель передал "
            "результат работ, заказчик принял его без замечаний.",
            "Письмо контрагенту. Предлагаем продлить срок действия договора "
            "до конца года; согласие второй стороны пока не получено.",
            "Протокол совещания. Обсуждалось изменение цены договора и "
            "срока поставки. Решение сторонами не принято.",
        ]
        classifier = DocumentClassifier()
        for text in examples:
            with self.subTest(text=text[:35]):
                self.assertTrue(classifier.classify(text)["review_required"])

    def test_model_version_identifies_the_diversified_dataset(self):
        text = (
            "Договор поставки № 1. Поставщик передает товар, покупатель оплачивает его."
        )
        self.assertEqual(
            "tfidf-logreg-v4", DocumentClassifier().classify(text)["model_version"]
        )


if __name__ == "__main__":
    unittest.main()
