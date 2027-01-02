import unittest

from app.main import RiskAnalysisRequest, analyze_risks_text
from app.services.contract_risk_analyzer import ContractRiskAnalyzer


class ContractRiskAnalyzerTest(unittest.TestCase):
    """проверяет итоговую оценку риска на типичных и неполных текстах договора."""

    def setUp(self):
        self.analyzer = ContractRiskAnalyzer()

    def test_contract_without_risk_terms_has_low_level_and_no_findings(self):
        result = self.analyzer.analyze(
            "Договор поставки. Поставщик передает оборудование 10 декабря."
        )

        self.assertEqual("LOW", result["risk_level"])
        self.assertEqual(0, result["risk_score"])
        self.assertEqual([], result["risks"])

    def test_penalty_is_counted_once_even_when_repeated(self):
        result = self.analyzer.analyze(
            "За просрочку предусмотрена неустойка и штраф. Размер штрафа согласован сторонами."
        )

        self.assertEqual("MEDIUM", result["risk_level"])
        self.assertEqual(20, result["risk_score"])
        self.assertEqual(["PENALTY"], [risk["code"] for risk in result["risks"]])
        self.assertIn("неустойка", result["risks"][0]["evidence"])

    def test_risk_points_to_original_pdf_page_after_blank_page(self):
        pages = [
            "Договор поставки. Поставщик передаёт оборудование.",
            "",
            "За просрочку заказчик уплачивает пеню 0,1 % за день.",
        ]
        result = self.analyzer.analyze(
            "\n\n".join(filter(None, pages)), page_texts=pages
        )

        self.assertEqual(3, result["risks"][0]["pageNumber"])

    def test_page_is_unknown_when_text_does_not_match_pages(self):
        result = self.analyzer.analyze(
            "За просрочку заказчик уплачивает пеню 0,1 % за день.",
            page_texts=["Совсем другой текст."],
        )

        self.assertIsNone(result["risks"][0]["pageNumber"])

    def test_unilateral_termination_and_liability_limit_raise_high_risk(self):
        result = self.analyzer.analyze(
            "Заказчик вправе в одностороннем порядке расторгнуть договор. "
            "Исполнитель не несет ответственности за задержку."
        )

        self.assertEqual("HIGH", result["risk_level"])
        self.assertEqual(55, result["risk_score"])
        self.assertEqual(
            {"UNILATERAL_TERMINATION", "LIABILITY_LIMITATION"},
            {risk["code"] for risk in result["risks"]},
        )

    def test_risk_formulations_and_safe_contexts(self):
        cases = (
            (
                "PENALTY",
                "MEDIUM",
                20,
                "За просрочку заказчик уплачивает пеню 0,1 % за день.",
                "Неустойка за просрочку не начисляется.",
            ),
            (
                "UNILATERAL_TERMINATION",
                "HIGH",
                30,
                "Заказчик вправе отказаться от исполнения договора, письменно уведомив исполнителя.",
                "Заказчик не вправе отказаться от исполнения договора без согласия исполнителя.",
            ),
            (
                "AUTO_RENEWAL",
                "MEDIUM",
                15,
                "Если никто не заявит возражений, договор считается продлённым на год.",
                "Срок исполнения обязательств автоматически продлевается на время форс-мажора.",
            ),
            (
                "ADVANCE_PAYMENT",
                "MEDIUM",
                15,
                "Оплата товара производится до его передачи покупателю.",
                "Аванс по договору не предусмотрен.",
            ),
            (
                "LIABILITY_LIMITATION",
                "HIGH",
                25,
                "Ответственность исполнителя не превышает стоимость оказанных услуг.",
                "Ответственность исполнителя не ограничивается стоимостью услуг.",
            ),
            (
                "SHORT_NOTICE",
                "MEDIUM",
                10,
                "Сторона обязана уведомить другую о прекращении договора за три рабочих дня.",
                "Склад уведомляет покупателя о доставке товара за три рабочих дня.",
            ),
        )

        for code, severity, weight, positive, negative in cases:
            with self.subTest(code=code, context="positive"):
                result = self.analyzer.analyze(positive)
                self.assertEqual([code], [risk["code"] for risk in result["risks"]])
                self.assertEqual(severity, result["risks"][0]["severity"])
                self.assertEqual(weight, result["risk_score"])
            with self.subTest(code=code, context="negative"):
                result = self.analyzer.analyze(negative)
                self.assertNotIn(code, [risk["code"] for risk in result["risks"]])

    def test_first_negated_clause_does_not_hide_later_risk(self):
        result = self.analyzer.analyze(
            "Аванс не предусмотрен. Заказчик перечисляет предоплату 30 % до поставки."
        )
        self.assertEqual(
            ["ADVANCE_PAYMENT"], [risk["code"] for risk in result["risks"]]
        )
        self.assertIn("предоплату", result["risks"][0]["evidence"])

    def test_related_terms_in_separate_sentences_do_not_make_one_risk(self):
        result = self.analyzer.analyze(
            "Стороны обсуждают односторонний акт. Договор может быть расторгнут по соглашению. "
            "Продление поставки согласовано. Автоматический расчёт выполняет система. "
            "Уведомление получено. Поставка состоится через 3 дня."
        )
        self.assertEqual([], result["risks"])

    def test_penalty_reference_and_unrelated_word_are_not_sanctions(self):
        result = self.analyzer.analyze(
            "Выплата штрафа не освобождает сторону от исполнения договора. "
            "Пенсионный фонд получает отчёт."
        )
        self.assertEqual([], result["risks"])

    def test_renewal_of_performance_is_not_renewal_of_contract(self):
        result = self.analyzer.analyze(
            "В договоре установлено, что срок исполнения обязательств "
            "автоматически продлевается при форс-мажоре."
        )
        self.assertEqual([], result["risks"])

    def test_prohibited_unilateral_refusal_is_not_a_risk_finding(self):
        result = self.analyzer.analyze(
            "Односторонний отказ от исполнения договора не предусмотрен."
        )
        self.assertEqual([], result["risks"])

    def test_short_notice_for_delivery_is_not_a_contract_decision(self):
        result = self.analyzer.analyze(
            "Склад уведомляет покупателя о доставке товара за 3 рабочих дня."
        )
        self.assertEqual([], result["risks"])

    def test_short_notice_for_breach_is_a_risk_finding(self):
        result = self.analyzer.analyze(
            "Сторона уведомляет другую о нарушении договора за 3 дня."
        )
        self.assertEqual(["SHORT_NOTICE"], [risk["code"] for risk in result["risks"]])

    def test_unilateral_change_is_not_unilateral_termination(self):
        result = self.analyzer.analyze(
            "Заказчик вправе в одностороннем порядке изменять договор. "
            "Исполнителя уведомляют об изменении за 2 календарных дня."
        )
        self.assertEqual(["SHORT_NOTICE"], [risk["code"] for risk in result["risks"]])

    def test_advance_is_payment_before_service_or_delivery(self):
        for text in (
            "Оплата производится до поставки товара.",
            "Оплата производится до начала оказания услуг.",
        ):
            with self.subTest(text=text):
                result = self.analyzer.analyze(text)
                self.assertEqual(
                    ["ADVANCE_PAYMENT"],
                    [risk["code"] for risk in result["risks"]],
                )

    def test_refund_of_advance_is_not_advance_payment(self):
        result = self.analyzer.analyze("Возврат аванса производится в течение месяца.")
        self.assertEqual([], result["risks"])

    def test_mutual_termination_is_not_unilateral_termination(self):
        result = self.analyzer.analyze(
            "Заказчик вправе расторгнуть договор по соглашению сторон."
        )
        self.assertEqual([], result["risks"])

    def test_risk_score_is_capped_and_each_category_is_counted_once(self):
        result = self.analyzer.analyze(
            "За просрочку уплачивается неустойка. Неустойка начисляется ежедневно. "
            "Заказчик вправе в одностороннем порядке расторгнуть договор. "
            "Договор автоматически продлевается. Заказчик перечисляет аванс 50 %. "
            "Ответственность исполнителя ограничена стоимостью услуг. "
            "Сторона уведомляет о расторжении договора за 3 дня."
        )
        self.assertEqual(6, result["risk_count"])
        self.assertEqual(100, result["risk_score"])

    def test_java_response_fields_keep_high_risk_and_version(self):
        result = analyze_risks_text(
            RiskAnalysisRequest(
                text="Заказчик вправе отказаться от исполнения договора."
            )
        )
        self.assertEqual("HIGH", result["riskLevel"])
        self.assertEqual(30, result["riskScore"])
        self.assertEqual(1, result["riskCount"])
        self.assertEqual("contract-risk-rules-v3", result["analyzerVersion"])


if __name__ == "__main__":
    unittest.main()
