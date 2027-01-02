"""отмечает явные ошибки извлечённого текста, не меняя его содержание."""

import re


REPEATED_WORD = re.compile(r"(?iu)(?<!\w)([a-zа-яё]{3,})(?:\s+\1){11,}(?!\w)")
REPEATED_LETTER = re.compile(r"(?iu)([a-zа-яё])\1{29,}")


def detect_text_quality_anomalies(text: str) -> list[str]:
    """возвращает осторожные причины для ручной проверки, если виден сбой OCR."""
    warnings = []
    if REPEATED_WORD.search(text):
        warnings.append("Повторяющийся текст: возможно, ошибка OCR.")
    if REPEATED_LETTER.search(text):
        warnings.append(
            "Длинная последовательность одинаковых букв: возможно, ошибка OCR."
        )
    return warnings
