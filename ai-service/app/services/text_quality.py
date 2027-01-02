"""отмечает явные ошибки извлечённого текста, не меняя его содержание."""

import re


REPEATED_WORD = re.compile(r"(?iu)(?<!\w)([a-zа-яё]{3,})(?:\s+\1){11,}(?!\w)")


def detect_text_quality_anomalies(text: str) -> list[str]:
    """возвращает осторожные причины для ручной проверки, если виден сбой OCR."""
    warnings = []
    if REPEATED_WORD.search(text):
        warnings.append("Повторяющийся текст: возможно, ошибка OCR.")
    return warnings
