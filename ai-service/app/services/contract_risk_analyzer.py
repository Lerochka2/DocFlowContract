import re
from dataclasses import dataclass
from typing import Pattern


ANALYZER_VERSION = "contract-risk-rules-v3"


@dataclass(frozen=True)
class RiskRule:
    """задаёт слова-маркеры, важность и пояснения для одного вида риска."""
    code: str
    title: str
    severity: str
    weight: int
    patterns: tuple[Pattern[str], ...]
    explanation: str
    recommendation: str


RISK_RULES = (
    RiskRule(
        code="PENALTY",
        title="Штрафы и неустойка",
        severity="MEDIUM",
        weight=20,
        patterns=(
            re.compile(
                r"\bнеустойк\w*\b",
                re.IGNORECASE,
            ),
            re.compile(
                r"\bштраф\w*\b",
                re.IGNORECASE,
            ),
            re.compile(
                r"\bпен(?:я|и|е|ю|ей|ям|ями|ях)\b",
                re.IGNORECASE,
            ),
        ),
        explanation=(
            "В договоре обнаружены условия о штрафах, "
            "пене или неустойке. Такие положения могут "
            "увеличивать финансовые последствия нарушения обязательств."
        ),
        recommendation=(
            "Проверить размер санкций, условия их начисления "
            "и соразмерность возможному нарушению."
        ),
    ),
    RiskRule(
        code="UNILATERAL_TERMINATION",
        title="Одностороннее расторжение",
        severity="HIGH",
        weight=30,
        patterns=(
            re.compile(
                r"\bодносторонн\w*\b[^.!?;]{0,100}\b"
                r"(расторж\w*|расторг\w*|отказ\w*)\b",
                re.IGNORECASE,
            ),
            re.compile(
                r"\b(расторж\w*|отказ\w*)\b[^.!?;]{0,100}\b"
                r"односторонн\w*\b",
                re.IGNORECASE,
            ),
            re.compile(
                r"\bвправе\b[^.!?;]{0,50}\b"
                r"(?:отказ\w*|расторг\w*)\b[^.!?;]{0,55}\b"
                r"договор\w*\b",
                re.IGNORECASE,
            ),
        ),
        explanation=(
            "Обнаружена возможность одностороннего прекращения "
            "или расторжения договора."
        ),
        recommendation=(
            "Проверить, для какой стороны предусмотрено это право, "
            "какие основания применяются и установлен ли срок уведомления."
        ),
    ),
    RiskRule(
        code="AUTO_RENEWAL",
        title="Автоматическая пролонгация",
        severity="MEDIUM",
        weight=15,
        patterns=(
            re.compile(
                r"\bавтоматическ\w*\b[^.!?;]{0,80}\b"
                r"(пролонг\w*|продл[её]н\w*|продлева\w*)\b",
                re.IGNORECASE,
            ),
            re.compile(
                r"\b(пролонг\w*|продл[её]н\w*|продлева\w*)\b"
                r"[^.!?;]{0,80}\bавтоматическ\w*\b",
                re.IGNORECASE,
            ),
            re.compile(
                r"\bдоговор\w*\b[^.!?;]{0,50}\b"
                r"считается\s+продл[её]н\w*\b",
                re.IGNORECASE,
            ),
        ),
        explanation=(
            "В договоре присутствует условие об автоматическом "
            "продлении срока действия."
        ),
        recommendation=(
            "Проверить порядок отказа от продления и срок, "
            "за который необходимо уведомить другую сторону."
        ),
    ),
    RiskRule(
        code="ADVANCE_PAYMENT",
        title="Предоплата или аванс",
        severity="MEDIUM",
        weight=15,
        patterns=(
            re.compile(
                r"\bпредоплат\w*\b",
                re.IGNORECASE,
            ),
            re.compile(
                r"\bаванс\w*\b",
                re.IGNORECASE,
            ),
            re.compile(
                r"\bоплат\w*\b[^.!?;]{0,50}\bдо\s+(?:его\s+)?"
                r"(?:поставк\w*|передач\w*|начала\s+оказани\w*)\b",
                re.IGNORECASE,
            ),
        ),
        explanation=(
            "Обнаружено условие о предварительной оплате "
            "или авансовом платеже."
        ),
        recommendation=(
            "Проверить размер предоплаты, условия возврата средств "
            "и момент возникновения встречных обязательств."
        ),
    ),
    RiskRule(
        code="LIABILITY_LIMITATION",
        title="Ограничение ответственности",
        severity="HIGH",
        weight=25,
        patterns=(
            re.compile(
                r"\bне\s+нес[её]т\s+ответственност\w*\b",
                re.IGNORECASE,
            ),
            re.compile(
                r"\bосвобожда\w*\s+от\s+ответственност\w*\b",
                re.IGNORECASE,
            ),
            re.compile(
                r"\bответственност\w*\b[^.!?;]{0,70}\b"
                r"(ограничива\w*|ограничен\w*)\b",
                re.IGNORECASE,
            ),
            re.compile(
                r"\b(ограничить|ограничивается|ограничена|"
                r"ограничен|ограничены|ограничение)\b"
                r"[^.!?;]{0,70}\bответственност\w*\b",
                re.IGNORECASE,
            ),
            re.compile(
                r"\bответственност\w*\b[^.!?;]{0,50}\b"
                r"не\s+превыша\w*\b[^.!?;]{0,35}\b"
                r"(?:стоимост\w*|сумм\w*|цен\w*)\b",
                re.IGNORECASE,
            ),
        ),
        explanation=(
            "Найдены положения, которые могут исключать "
            "или ограничивать ответственность одной из сторон."
        ),
        recommendation=(
            "Проверить баланс ответственности сторон и перечень случаев, "
            "в которых сторона освобождается от ответственности."
        ),
    ),
    RiskRule(
        code="SHORT_NOTICE",
        title="Короткий срок уведомления",
        severity="MEDIUM",
        weight=10,
        patterns=(
            re.compile(
                r"\bуведом\w*[^.!?;]{0,100}\b"
                r"(?:1|2|3|4|5)\s+"
                r"(?:календарн\w+\s+|рабоч\w+\s+)?"
                r"дн",
                re.IGNORECASE,
            ),
            re.compile(
                r"\bуведом\w*[^.!?;]{0,100}\b"
                r"(?:один|одного|два|двух|три|трех|трёх|"
                r"четыре|четырех|четырёх|пять|пяти)\s+"
                r"(?:календарн\w+\s+|рабоч\w+\s+)?дн\w*\b",
                re.IGNORECASE,
            ),
        ),
        explanation=(
            "Обнаружен короткий срок для направления уведомления."
        ),
        recommendation=(
            "Проверить, достаточно ли указанного срока "
            "для выполнения соответствующего обязательства."
        ),
    ),
)


class ContractRiskAnalyzer:
    """ищет в тексте договора условия риска по набору правил."""

    def analyze(self, text: str, page_texts: list[str] | None = None) -> dict:
        """ищет совпадения с правилами и суммирует веса найденных рисков."""
        cleaned_text = self._normalize_text(text)

        if not cleaned_text:
            raise ValueError(
                "Текст договора отсутствует"
            )

        page_ranges = self._page_ranges(cleaned_text, page_texts)

        findings = []

        for rule in RISK_RULES:
            finding = self._find_risk(
                cleaned_text,
                rule,
                page_ranges,
            )

            if finding is not None:
                findings.append(finding)

        risk_score = min(
            100,
            sum(
                finding["weight"]
                for finding in findings
            ),
        )

        risk_level = self._risk_level(
            risk_score,
            findings,
        )

        return {
            "risk_level": risk_level,
            "risk_score": risk_score,
            "risk_count": len(findings),
            "risks": findings,
            "summary": self._build_summary(
                risk_level,
                len(findings),
            ),
            "analyzer_version": ANALYZER_VERSION,
        }

    def _find_risk(
        self,
        text: str,
        rule: RiskRule,
        page_ranges: list[tuple[int, int, int]],
    ) -> dict | None:
        """ищет первое применимое совпадение и формирует найденный риск."""
        matches = []

        for pattern in rule.patterns:
            for match in pattern.finditer(text):
                if self._is_applicable(text, match, rule.code):
                    matches.append(match)
                    break

        if not matches:
            return None

        first_match = min(
            matches,
            key=lambda item: item.start(),
        )

        return {
            "code": rule.code,
            "title": rule.title,
            "severity": rule.severity,
            "weight": rule.weight,
            "evidence": self._extract_evidence(
                text,
                first_match.start(),
                first_match.end(),
            ),
            "pageNumber": next(
                (number for start, end, number in page_ranges
                 if start <= first_match.start() < end),
                None,
            ),
            "explanation": rule.explanation,
            "recommendation": rule.recommendation,
        }

    def _is_applicable(self, text: str, match: re.Match[str], code: str) -> bool:
        """отсекает явные отрицания и неподходящий предмет условия."""
        before = re.split(
            r"[.!?;]\s+",
            text[max(0, match.start() - 160):match.start()],
        )[-1]
        after = re.split(
            r"[.!?;]\s+",
            text[match.end():match.end() + 160],
        )[0]
        clause = before + match.group() + after

        if code == "PENALTY":
            if re.search(
                r"\bне\s+(?:начисля|предусмотрен|взыскива|применя|установлен)\w*\b",
                after[:80], re.I,
            ):
                return False
            if re.search(r"\bне\s+предусмотрен\w*\s*$", before, re.I):
                return False
            if (
                re.search(r"\bвыплат\w*\s+$", before, re.I)
                and re.search(r"^\s*не\s+освобожда", after, re.I)
            ):
                return False

        if code == "UNILATERAL_TERMINATION":
            if re.search(r"\bпо\s+соглашению\s+сторон\b", clause, re.I):
                return False
            if re.search(
                r"\bне\s+(?:вправе|может)\b",
                before[-60:] + match.group(), re.I,
            ):
                return False
            if re.search(
                r"\bне\s+(?:допускается|разрешается|предусмотрен\w*)\b",
                after[:60], re.I,
            ):
                return False

        if code == "AUTO_RENEWAL":
            if not re.search(r"\b(?:договор\w*|соглашен\w*)\b", clause, re.I):
                return False
            if re.search(
                r"\bсрок\s+(?:исполнени\w*|поставк\w*|оказани\w*|доставк\w*)\b",
                before + match.group(), re.I,
            ):
                return False
            if re.search(
                r"\bне\s+(?:продлева\w*|продл[её]н\w*|пролонг\w*)\b",
                clause, re.I,
            ):
                return False

        if code == "ADVANCE_PAYMENT":
            if re.search(
                r"\bне\s+(?:предусмотрен\w*|уплачива\w*|внос\w*)\b",
                after[:80], re.I,
            ):
                return False
            if re.search(r"\bне\s+предусмотрен\w*\s*$", before, re.I):
                return False
            if re.search(r"\bвозврат\w*\s*$", before, re.I):
                return False
            if (
                re.search(r"^авансов\w*$", match.group(), re.I)
                and re.search(r"^\s*отч[её]т\w*", after, re.I)
            ):
                return False

        if code == "LIABILITY_LIMITATION":
            if re.search(r"\bне\s+огранич(?:ива|ен)\w*\b", clause, re.I):
                return False

        if code == "SHORT_NOTICE":
            if not re.search(
                r"\b(?:прекращ\w*|расторж\w*|продл[её]н\w*|"
                r"отказ\w*|нарушени\w*|непреодолим\w*|"
                r"форс-мажор\w*|претензи\w*|изменени\w*)\b",
                clause, re.I,
            ):
                return False

        return True

    def _extract_evidence(
        self,
        text: str,
        start: int,
        end: int,
    ) -> str:
        """вырезает короткий фрагмент договора вокруг найденного условия."""
        left = max(
            0,
            start - 100,
        )

        right = min(
            len(text),
            end + 140,
        )

        fragment = text[left:right].strip()

        fragment = re.sub(
            r"\s+",
            " ",
            fragment,
        )

        if left > 0:
            fragment = "… " + fragment

        if right < len(text):
            fragment = fragment + " …"

        return fragment

    def _page_ranges(
        self,
        cleaned_text: str,
        page_texts: list[str] | None,
    ) -> list[tuple[int, int, int]]:
        """сопоставляет позиции в тексте с исходными страницами PDF."""
        if not page_texts:
            return []

        pages = [(number, self._normalize_text(page))
                 for number, page in enumerate(page_texts, start=1)]
        nonempty = [(number, page) for number, page in pages if page]
        if " ".join(page for _, page in nonempty) != cleaned_text:
            return []

        ranges = []
        offset = 0
        for number, page in nonempty:
            if offset:
                offset += 1
            ranges.append((offset, offset + len(page), number))
            offset += len(page)
        return ranges

    def _normalize_text(
        self,
        text: str,
    ) -> str:
        """убирает лишние пробелы перед поиском условий риска."""
        return re.sub(
            r"\s+",
            " ",
            text,
        ).strip()

    def _risk_level(
        self,
        score: int,
        findings: list[dict],
    ) -> str:
        """определяет общий уровень риска по весу и важности найденных условий."""
        severities = {
            str(
                finding.get(
                    "severity",
                    "",
                )
            ).upper()
            for finding in findings
        }

        if (
            "HIGH" in severities
            or score >= 55
        ):
            return "HIGH"

        if (
            "MEDIUM" in severities
            or score >= 25
        ):
            return "MEDIUM"

        return "LOW"

    def _build_summary(
        self,
        level: str,
        risk_count: int,
    ) -> str:
        """подбирает краткий вывод по общему уровню риска."""
        if risk_count == 0:
            return (
                "Явные рискованные условия по заданным "
                "правилам не обнаружены."
            )

        if level == "HIGH":
            return (
                "Обнаружены условия, требующие повышенного "
                "внимания при юридической проверке договора."
            )

        if level == "MEDIUM":
            return (
                "Обнаружены отдельные условия, которые "
                "рекомендуется дополнительно проверить."
            )

        return (
            "Обнаружены отдельные условия с низким "
            "уровнем совокупного риска."
        )
