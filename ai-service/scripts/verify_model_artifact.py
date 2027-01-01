"""проверяет, что версия модели связана с зафиксированными данными и настройками."""

import hashlib
import json
from pathlib import Path

from app.services.document_classifier import MODEL_VERSION


ROOT = Path(__file__).resolve().parents[1]
MODEL = ROOT / "models" / "document_classifier.joblib"
DATASET = ROOT / "data" / "documents_dataset.csv"
CONFIG = ROOT / "config" / "training.json"
METADATA = MODEL.with_suffix(".metadata.json")


def verify() -> None:
    """отклоняет незарегистрированную замену артефакта или выборки."""
    metadata = json.loads(METADATA.read_text(encoding="utf-8"))
    config = json.loads(CONFIG.read_text(encoding="utf-8"))
    if metadata["model_version"] != config["model_version"]:
        raise ValueError("Версия модели не совпадает с настройками обучения")
    if metadata["model_version"] != MODEL_VERSION:
        raise ValueError("Версия модели не совпадает с версией AI-сервиса")
    if metadata["random_state"] != config["random_state"]:
        raise ValueError("Seed обучения не совпадает с настройками")
    for path, field in (
        (MODEL, "model_sha256"),
        (DATASET, "dataset_sha256"),
        (CONFIG, "training_config_sha256"),
    ):
        payload = path.read_bytes()
        if path != MODEL:
            payload = payload.replace(b"\r\n", b"\n")
        actual = hashlib.sha256(payload).hexdigest()
        if actual.casefold() != metadata[field].casefold():
            raise ValueError(f"Контрольная сумма {path.name} не совпадает")


if __name__ == "__main__":
    verify()
    print("Модель, выборка и настройки совпадают с метаданными")
