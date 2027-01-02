"""осторожно выделяет явные формы документов вне классов модели."""

import re


def detect_unsupported_form(text: str) -> dict[str, str] | None:
    """ищет только заголовки посторонних форм в начале документа."""
    prefix = text[:850].casefold()
    lines = [" ".join(line.split()) for line in prefix.splitlines()]

    # если заголовок договора уже указан, упоминание других форм ниже не меняет его тип.
    if re.search(
        r"(?m)^\s*(?:договор|дополнительное соглашение|соглашение)\b", prefix[:300]
    ):
        return None

    for line in lines[:18]:
        if re.fullmatch(r"и\s*з\s*в\s*е\s*щ\s*е\s*н\s*и\s*е", line):
            return {"form": "Извещение о закупке", "matched_heading": "Извещение"}

    if "заявка на участие в аукционе" in prefix[:450]:
        return {
            "form": "Заявка на участие в аукционе",
            "matched_heading": "Заявка на участие в аукционе",
        }

    if "общие положения" in prefix[:200] and "настоящее положение" in prefix[:550]:
        return {"form": "Положение", "matched_heading": "Настоящее положение"}

    if any(re.fullmatch("приказ", line) for line in lines[:18]) and re.search(
        r"приказыва[юiо]|приказьва", prefix
    ):
        return {"form": "Приказ", "matched_heading": "Приказ"}

    for line in lines[:18]:
        match = re.match(
            r"акт (?:сдачи|при[её]мки|выполненных|оказанных)[^\n]{0,100}", line
        )
        if match:
            return {"form": "Акт сдачи-приемки", "matched_heading": match.group(0)}

    if re.search(r"(?m)^\s*уведомление\s+о\s+возврате", prefix):
        return {
            "form": "Уведомление о возврате",
            "matched_heading": "Уведомление о возврате",
        }

    return None
