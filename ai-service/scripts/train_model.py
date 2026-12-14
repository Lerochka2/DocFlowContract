import csv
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
)
from sklearn.pipeline import Pipeline

from app.services.document_classifier import CONFIDENCE_THRESHOLD


RANDOM_STATE = 42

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


def split_by_family(labels: list[str], families: list[str]) -> tuple[list[int], list[int]]:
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
        eligible = [family for family in sorted(groups)
                    if len(groups[family]) >= max(2, total // 10)]
        if not eligible:
            eligible = sorted(groups)
        target = total * 0.20
        distance = min(abs(len(groups[family]) - target) for family in eligible)
        nearest = [family for family in eligible
                   if abs(len(groups[family]) - target) == distance]
        selected = generator.choice(nearest)
        held_out.update(groups[selected])

    train = [index for index in range(len(labels)) if index not in held_out]
    test = sorted(held_out)
    return train, test


def build_pipeline() -> Pipeline:
    """собирает цепочку из TF-IDF и логистической регрессии."""
    return Pipeline(
        [
            (
                "tfidf",
                TfidfVectorizer(
                    lowercase=True,
                    ngram_range=(1, 2),
                    min_df=2,
                    max_features=30000,
                    sublinear_tf=True,
                ),
            ),
            (
                "classifier",
                LogisticRegression(
                    max_iter=2000,
                    class_weight="balanced",
                    random_state=RANDOM_STATE,
                ),
            ),
        ]
    )


def main() -> None:
    """обучает модель, измеряет качество и сохраняет готовый классификатор."""
    texts, labels, families = load_dataset()

    if len(texts) < 40:
        raise RuntimeError(
            "Недостаточно данных для обучения"
        )

    train_indices, test_indices = split_by_family(labels, families)
    x_train = [texts[index] for index in train_indices]
    x_test = [texts[index] for index in test_indices]
    y_train = [labels[index] for index in train_indices]
    y_test = [labels[index] for index in test_indices]

    model = build_pipeline()

    print(
        f"Training samples: {len(x_train)}"
    )
    print(
        f"Test samples: {len(x_test)}"
    )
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
    print(
        f"Accuracy: {accuracy:.4f}"
    )
    print(
        "Проверка на отложенных семействах синтетических шаблонов; "
        "качество на отдельных PDF измеряет scripts.evaluate_classifier."
    )

    print()
    print(
        "Classification report:"
    )

    print(
        classification_report(
            y_test,
            predictions,
            digits=4,
            zero_division=0,
        )
    )

    print(
        "Confusion matrix:"
    )

    labels_order = sorted(
        set(labels)
    )

    matrix = confusion_matrix(
        y_test,
        predictions,
        labels=labels_order,
    )

    print(
        "Labels:"
    )

    print(
        labels_order
    )

    print(
        matrix
    )

    probabilities = model.predict_proba(x_test)
    confidences = probabilities.max(axis=1)
    accepted = confidences >= CONFIDENCE_THRESHOLD
    wrong = predictions != y_test
    print(f"Accepted at {CONFIDENCE_THRESHOLD:.2f}: {int(accepted.sum())}/{len(y_test)}")
    print(f"Wrong accepted: {int((accepted & wrong).sum())}")
    print("Errors by expected/predicted class:")
    print(dict(Counter((expected, predicted) for expected, predicted, error
                       in zip(y_test, predictions, wrong) if error)))
    shown_errors = 0
    for index, (expected, predicted, confidence, error) in enumerate(
        zip(y_test, predictions, confidences, wrong)
    ):
        if error and shown_errors < 10:
            print(f"  sample {test_indices[index]}: {expected} -> {predicted}, "
                  f"confidence={confidence:.3f}, accepted={bool(accepted[index])}")
            shown_errors += 1
    if int(wrong.sum()) > shown_errors:
        print(f"  ... and {int(wrong.sum()) - shown_errors} more errors")

    MODEL_PATH.parent.mkdir(
        parents=True,
        exist_ok=True,
    )

    # после оценки обучаем сохраняемую модель на всех доступных примерах.
    model.fit(texts, labels)
    joblib.dump(model, MODEL_PATH)

    print()
    print(
        f"Model saved: {MODEL_PATH}"
    )


if __name__ == "__main__":
    main()
