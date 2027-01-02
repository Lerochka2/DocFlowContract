import csv
import hashlib
import json
from collections import Counter, defaultdict
from pathlib import Path
import random

import joblib

from sklearn.feature_extraction.text import TfidfVectorizer
from sklearn.linear_model import LogisticRegression
from sklearn.metrics import (
    accuracy_score,
    classification_report,
    confusion_matrix,
    f1_score,
    recall_score,
)
from sklearn.model_selection import StratifiedGroupKFold
from sklearn.pipeline import Pipeline

from app.services.document_classifier import CONFIDENCE_THRESHOLD


CONFIG_PATH = Path(__file__).resolve().parents[1] / "config" / "training.json"
TRAINING_CONFIG = json.loads(CONFIG_PATH.read_text(encoding="utf-8"))
RANDOM_STATE = int(TRAINING_CONFIG["random_state"])

DATASET_PATH = Path("data") / "documents_dataset.csv"
MODEL_PATH = Path("models") / "document_classifier.joblib"


def load_dataset() -> tuple[list[str], list[str], list[str]]:
    """читает тексты, типы и семейства учебных шаблонов."""
    texts: list[str] = []
    labels: list[str] = []
    families: list[str] = []

    with DATASET_PATH.open(
        "r",
        encoding="utf-8",
        newline="",
    ) as csv_file:
        reader = csv.DictReader(csv_file)

        for row in reader:
            text = row["text"].strip()
            label = row["label"].strip()
            family = row["family"].strip()

            if text and label and family:
                texts.append(text)
                labels.append(label)
                families.append(family)

    return texts, labels, families


def split_by_family(
    labels: list[str], families: list[str]
) -> tuple[list[int], list[int]]:
    """оставляет по одному целому семейству каждого класса для проверки."""
    if len(labels) != len(families):
        raise ValueError("Labels and families must have the same length")

    grouped: dict[str, dict[str, list[int]]] = defaultdict(lambda: defaultdict(list))
    owner: dict[str, str] = {}
    for index, (label, family) in enumerate(zip(labels, families)):
        if family in owner and owner[family] != label:
            raise ValueError(f"Family {family} contains several classes")
        owner[family] = label
        grouped[label][family].append(index)

    held_out = set()
    generator = random.Random(RANDOM_STATE)
    for label in sorted(grouped):
        groups = grouped[label]
        if len(groups) < 2:
            raise ValueError(f"Class {label} needs at least two template families")
        total = sum(map(len, groups.values()))
        eligible = [
            family
            for family in sorted(groups)
            if len(groups[family]) >= max(2, total // 10)
        ]
        if not eligible:
            eligible = sorted(groups)
        target = total * 0.20
        distance = min(abs(len(groups[family]) - target) for family in eligible)
        nearest = [
            family
            for family in eligible
            if abs(len(groups[family]) - target) == distance
        ]
        selected = generator.choice(nearest)
        held_out.update(groups[selected])

    train = [index for index in range(len(labels)) if index not in held_out]
    test = sorted(held_out)
    return train, test


def build_pipeline() -> Pipeline:
    """собирает цепочку из TF-IDF и логистической регрессии."""
    tfidf = TRAINING_CONFIG["tfidf"]
    regression = TRAINING_CONFIG["logistic_regression"]
    return Pipeline(
        [
            (
                "tfidf",
                TfidfVectorizer(
                    lowercase=tfidf["lowercase"],
                    ngram_range=tuple(tfidf["ngram_range"]),
                    min_df=tfidf["min_df"],
                    max_features=tfidf["max_features"],
                    sublinear_tf=tfidf["sublinear_tf"],
                ),
            ),
            (
                "classifier",
                LogisticRegression(
                    max_iter=regression["max_iter"],
                    class_weight=regression["class_weight"],
                    random_state=RANDOM_STATE,
                ),
            ),
        ]
    )


def grouped_cross_validation(
    texts: list[str], labels: list[str], families: list[str]
) -> dict:
    """оценивает модель на трёх фолдах без пересечения семейств шаблонов."""
    expected: list[str] = []
    predicted: list[str] = []
    confidences: list[float] = []
    splitter = StratifiedGroupKFold(n_splits=3, shuffle=True, random_state=RANDOM_STATE)

    for train_indices, test_indices in splitter.split(texts, labels, families):
        if {families[index] for index in train_indices} & {
            families[index] for index in test_indices
        }:
            raise ValueError("Template family leaked between training and validation")
        model = build_pipeline()
        model.fit(
            [texts[index] for index in train_indices],
            [labels[index] for index in train_indices],
        )
        expected.extend(labels[index] for index in test_indices)
        predicted.extend(model.predict([texts[index] for index in test_indices]))
        confidences.extend(
            model.predict_proba([texts[index] for index in test_indices]).max(axis=1)
        )

    accepted = [
        confidence >= CONFIDENCE_THRESHOLD and guess != "OTHER"
        for confidence, guess in zip(confidences, predicted)
    ]
    label_order = sorted(set(labels))
    return {
        "samples": len(expected),
        "macro_f1": float(f1_score(expected, predicted, average="macro")),
        "prolongation_recall": float(
            recall_score(
                expected,
                predicted,
                labels=["AMENDMENT_PROLONGATION"],
                average="macro",
                zero_division=0,
            )
        ),
        "accepted": sum(accepted),
        "wrong_accepted": sum(
            accept and actual != guess
            for accept, actual, guess in zip(accepted, expected, predicted)
        ),
        "classification_report": classification_report(
            expected, predicted, digits=4, zero_division=0
        ),
        "confusion_matrix": confusion_matrix(expected, predicted, labels=label_order),
        "labels": label_order,
    }


def main() -> None:
    """обучает модель, измеряет качество и сохраняет готовый классификатор."""
    texts, labels, families = load_dataset()

    if len(texts) < 40:
        raise RuntimeError("Недостаточно данных для обучения")

    train_indices, test_indices = split_by_family(labels, families)
    x_train = [texts[index] for index in train_indices]
    x_test = [texts[index] for index in test_indices]
    y_train = [labels[index] for index in train_indices]
    y_test = [labels[index] for index in test_indices]

    model = build_pipeline()

    print(f"Training samples: {len(x_train)}")
    print(f"Test samples: {len(x_test)}")
    print(f"Train families: {len({families[index] for index in train_indices})}")
    print(f"Test families: {len({families[index] for index in test_indices})}")

    model.fit(
        x_train,
        y_train,
    )

    predictions = model.predict(x_test)

    accuracy = accuracy_score(
        y_test,
        predictions,
    )

    print()
    print(f"Accuracy: {accuracy:.4f}")
    print(
        "Проверка на отложенных семействах синтетических шаблонов; "
        "качество на отдельных PDF измеряет scripts.evaluate_classifier."
    )

    print()
    print("Classification report:")

    print(
        classification_report(
            y_test,
            predictions,
            digits=4,
            zero_division=0,
        )
    )

    print("Confusion matrix:")

    labels_order = sorted(set(labels))

    matrix = confusion_matrix(
        y_test,
        predictions,
        labels=labels_order,
    )

    print("Labels:")

    print(labels_order)

    print(matrix)

    probabilities = model.predict_proba(x_test)
    confidences = probabilities.max(axis=1)
    accepted = (confidences >= CONFIDENCE_THRESHOLD) & (predictions != "OTHER")
    wrong = predictions != y_test
    print(
        f"Accepted at {CONFIDENCE_THRESHOLD:.2f}: {int(accepted.sum())}/{len(y_test)}"
    )
    print(f"Wrong accepted: {int((accepted & wrong).sum())}")
    print("Errors by expected/predicted class:")
    print(
        dict(
            Counter(
                (expected, predicted)
                for expected, predicted, error in zip(y_test, predictions, wrong)
                if error
            )
        )
    )
    shown_errors = 0
    for index, (expected, predicted, confidence, error) in enumerate(
        zip(y_test, predictions, confidences, wrong)
    ):
        if error and shown_errors < 10:
            print(
                f"  sample {test_indices[index]}: {expected} -> {predicted}, "
                f"confidence={confidence:.3f}, accepted={bool(accepted[index])}"
            )
            shown_errors += 1
    if int(wrong.sum()) > shown_errors:
        print(f"  ... and {int(wrong.sum()) - shown_errors} more errors")

    grouped = grouped_cross_validation(texts, labels, families)
    print("\nThree-fold validation with disjoint template families:")
    print(f"Macro F1: {grouped['macro_f1']:.4f}")
    print(f"Prolongation recall: {grouped['prolongation_recall']:.4f}")
    print(
        f"Accepted at {CONFIDENCE_THRESHOLD:.2f}: "
        f"{grouped['accepted']}/{grouped['samples']}"
    )
    print(f"Wrong accepted: {grouped['wrong_accepted']}")
    print(grouped["classification_report"])
    print("Labels:", grouped["labels"])
    print(grouped["confusion_matrix"])

    MODEL_PATH.parent.mkdir(
        parents=True,
        exist_ok=True,
    )

    # после оценки обучаем сохраняемую модель на всех доступных примерах.
    model.fit(texts, labels)
    joblib.dump(model, MODEL_PATH)
    metadata = {
        "model_version": TRAINING_CONFIG["model_version"],
        "dataset_sha256": hashlib.sha256(
            DATASET_PATH.read_bytes().replace(b"\r\n", b"\n")
        ).hexdigest(),
        "model_sha256": hashlib.sha256(MODEL_PATH.read_bytes()).hexdigest(),
        "training_config_sha256": hashlib.sha256(
            CONFIG_PATH.read_bytes().replace(b"\r\n", b"\n")
        ).hexdigest(),
        "samples": len(texts),
        "random_state": RANDOM_STATE,
    }
    MODEL_PATH.with_suffix(".metadata.json").write_text(
        json.dumps(metadata, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )

    print()
    print(f"Model saved: {MODEL_PATH}")


if __name__ == "__main__":
    main()
