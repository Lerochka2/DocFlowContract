"""проверяет сохранённую модель на отдельно размеченных локальных PDF.

в CSV хранятся только хеши текста и метки, без содержимого документов.
одинаковый текст учитывается один раз, даже если копий PDF несколько.
"""

import argparse
import csv
import hashlib
import json
from pathlib import Path

import joblib
import pymupdf

from app.services.document_classifier import CONFIDENCE_THRESHOLD


SERVICE_ROOT = Path(__file__).resolve().parents[1]
LABELS = {"CONTRACT", "AMENDMENT_CHANGE", "AMENDMENT_PROLONGATION", "APPENDIX", "OTHER"}


def extract_native_text(pdf_path: Path) -> str:
    """извлекает встроенный текст из всех страниц PDF без OCR."""
    with pymupdf.open(pdf_path) as document:
        return "\n\n".join(
            text for page in document if (text := page.get_text("text").strip())
        ).strip()


def load_manifest(path: Path) -> dict[str, str]:
    """читает эталонные типы документов по хешам их текста."""
    labels = {}
    with path.open("r", encoding="utf-8", newline="") as file:
        for row in csv.DictReader(file):
            digest, label = row["text_sha256"], row["label"]
            if label not in LABELS or len(digest) != 64:
                raise ValueError(f"Invalid evaluation entry: {digest[:12]}")
            if digest in labels and labels[digest] != label:
                raise ValueError(f"Conflicting labels for {digest[:12]}")
            labels[digest] = label
    return labels


def evaluate(pdf_root: Path, manifest_path: Path, model_path: Path) -> dict:
    """сравнивает прогнозы модели с разметкой независимых PDF."""
    labels = load_manifest(manifest_path)
    model = joblib.load(model_path)
    seen = set()
    unlabelled = set()
    predicted_labels = sorted(LABELS)
    summary = {
        "pdf_files_total": 0,
        "pdf_files_without_native_text": 0,
        "unlabelled_unique_texts": 0,
        "manifest_entries_total": len(labels),
        "manifest_entries_missing": 0,
        "matched_files": 0,
        "known_total": 0,
        "known_correct": 0,
        "known_accepted": 0,
        "wrong_accepted": 0,
        "correct_auto_accepted": 0,
        "unsafe_auto_accepted": 0,
        "other_total": 0,
        "other_accepted": 0,
        "errors": [],
        "confusion_matrix": {
            label: {predicted: 0 for predicted in predicted_labels}
            for label in sorted(LABELS)
        },
        "per_class": {
            label: {
                "support": 0,
                "predicted": 0,
                "correct": 0,
                "accepted": 0,
                "wrong_accepted": 0,
            }
            for label in sorted(LABELS - {"OTHER"})
        },
    }

    for pdf_path in sorted(pdf_root.glob("*.pdf")):
        summary["pdf_files_total"] += 1
        text = extract_native_text(pdf_path)
        if not text:
            summary["pdf_files_without_native_text"] += 1
            continue
        digest = hashlib.sha256(text.encode("utf-8")).hexdigest()
        expected = labels.get(digest)
        if expected is None:
            unlabelled.add(digest)
            continue
        summary["matched_files"] += 1
        if digest in seen:
            continue
        seen.add(digest)

        probabilities = model.predict_proba([text])[0]
        winner = int(probabilities.argmax())
        predicted = str(model.classes_[winner])
        confidence = float(probabilities[winner])
        accepted = predicted != "OTHER" and confidence >= CONFIDENCE_THRESHOLD

        summary["confusion_matrix"][expected][predicted] += 1
        if predicted in summary["per_class"]:
            summary["per_class"][predicted]["predicted"] += 1

        if expected == "OTHER":
            summary["other_total"] += 1
            summary["other_accepted"] += int(accepted)
        else:
            summary["known_total"] += 1
            summary["known_correct"] += int(predicted == expected)
            summary["known_accepted"] += int(accepted)
            summary["wrong_accepted"] += int(accepted and predicted != expected)
            summary["correct_auto_accepted"] += int(accepted and predicted == expected)
            class_result = summary["per_class"][expected]
            class_result["support"] += 1
            class_result["correct"] += int(predicted == expected)
            class_result["accepted"] += int(accepted)
            class_result["wrong_accepted"] += int(accepted and predicted != expected)

        if predicted != expected and expected != "OTHER":
            summary["errors"].append(
                {
                    "hash": digest[:12],
                    "expected": expected,
                    "predicted": predicted,
                    "confidence": round(confidence, 3),
                    "auto_accepted": accepted,
                }
            )

    summary["unlabelled_unique_texts"] = len(unlabelled)
    summary["manifest_entries_missing"] = len(labels.keys() - seen)
    summary["unsafe_auto_accepted"] = (
        summary["wrong_accepted"] + summary["other_accepted"]
    )
    if not seen:
        raise ValueError("No labelled PDFs from the manifest were found")
    for class_result in summary["per_class"].values():
        correct = class_result["correct"]
        support = class_result["support"]
        predicted = class_result["predicted"]
        precision = correct / predicted if predicted else 0.0
        recall = correct / support if support else 0.0
        class_result["precision"] = round(precision, 4)
        class_result["recall"] = round(recall, 4)
        class_result["f1"] = round(
            2 * precision * recall / (precision + recall)
            if precision + recall
            else 0.0,
            4,
        )
    return summary


def main() -> None:
    """принимает пути к PDF и модели, затем печатает результаты проверки."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--pdf-root", type=Path, default=SERVICE_ROOT.parent / "storage"
    )
    parser.add_argument(
        "--manifest",
        type=Path,
        default=SERVICE_ROOT / "data" / "classifier_eval_manifest.csv",
    )
    parser.add_argument(
        "--model",
        type=Path,
        default=SERVICE_ROOT / "models" / "document_classifier.joblib",
    )
    args = parser.parse_args()
    print(
        json.dumps(
            evaluate(args.pdf_root, args.manifest, args.model),
            ensure_ascii=False,
            indent=2,
        )
    )


if __name__ == "__main__":
    main()
