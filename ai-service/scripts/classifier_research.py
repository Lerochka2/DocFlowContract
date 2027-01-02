"""сравнивает признаки на одинаковых групповых фолдах и описывает модель v4."""

import argparse
import hashlib
import json
from pathlib import Path

import joblib
from sklearn.feature_extraction.text import TfidfVectorizer
from sklearn.linear_model import LogisticRegression
from sklearn.naive_bayes import ComplementNB, MultinomialNB
from sklearn.metrics import classification_report, confusion_matrix, f1_score
from sklearn.model_selection import StratifiedGroupKFold
from sklearn.pipeline import FeatureUnion, Pipeline

from app.services.document_classifier import CONFIDENCE_THRESHOLD
from app.services.pdf_text_extractor import PdfTextExtractor
from scripts.public_classifier_evaluation import (
    DEFAULT_CORPUS,
    DEFAULT_ROOT,
    build_case_pdfs,
    load_corpus,
)
from scripts.train_model import (
    DATASET_PATH,
    MODEL_PATH,
    RANDOM_STATE,
    build_pipeline,
    load_dataset,
)


def _classifier(*, c: float = 1.0) -> LogisticRegression:
    return LogisticRegression(
        max_iter=2000, class_weight="balanced", random_state=RANDOM_STATE, C=c
    )


def candidate_pipelines() -> dict[str, Pipeline]:
    """сравнивает признаки, силу регуляризации и семейства моделей."""

    def word():
        return TfidfVectorizer(
            lowercase=True,
            ngram_range=(1, 2),
            min_df=2,
            max_features=30000,
            sublinear_tf=True,
        )

    def char():
        return TfidfVectorizer(
            analyzer="char_wb",
            lowercase=True,
            ngram_range=(3, 5),
            min_df=2,
            max_features=30000,
            sublinear_tf=True,
        )

    return {
        "word_v4": build_pipeline(),
        "word_logreg_c_0_3": Pipeline(
            [
                ("tfidf", word()),
                ("classifier", _classifier(c=0.3)),
            ]
        ),
        "word_logreg_c_3": Pipeline(
            [
                ("tfidf", word()),
                ("classifier", _classifier(c=3.0)),
            ]
        ),
        "word_multinomial_nb": Pipeline(
            [
                ("tfidf", word()),
                ("classifier", MultinomialNB(alpha=1.0)),
            ]
        ),
        "word_complement_nb": Pipeline(
            [
                ("tfidf", word()),
                ("classifier", ComplementNB(alpha=1.0)),
            ]
        ),
        "char_3_5": Pipeline([("tfidf", char()), ("classifier", _classifier())]),
        "word_plus_char": Pipeline(
            [
                ("tfidf", FeatureUnion([("word", word()), ("char", char())])),
                ("classifier", _classifier()),
            ]
        ),
    }


def grouped_comparison(
    texts: list[str], labels: list[str], families: list[str]
) -> dict:
    """оценивает варианты на одних и тех же непересекающихся семействах."""
    splits = list(
        StratifiedGroupKFold(n_splits=3, shuffle=True, random_state=RANDOM_STATE).split(
            texts, labels, families
        )
    )
    for train, test in splits:
        if {families[i] for i in train} & {families[i] for i in test}:
            raise ValueError("Training family leaked into validation")
    order = sorted(set(labels))
    results = {}
    for name, model in candidate_pipelines().items():
        actual, guessed, confidence = [], [], []
        for train, test in splits:
            model.fit([texts[i] for i in train], [labels[i] for i in train])
            samples = [texts[i] for i in test]
            actual.extend(labels[i] for i in test)
            guessed.extend(model.predict(samples))
            confidence.extend(model.predict_proba(samples).max(axis=1))
        report = classification_report(
            actual, guessed, labels=order, output_dict=True, zero_division=0
        )
        results[name] = {
            "samples": len(actual),
            "macro_f1": round(float(f1_score(actual, guessed, average="macro")), 4),
            "accepted_at_0_80": int(sum(p >= CONFIDENCE_THRESHOLD for p in confidence)),
            "wrong_accepted": int(
                sum(
                    p >= CONFIDENCE_THRESHOLD and a != g
                    for a, g, p in zip(actual, guessed, confidence)
                )
            ),
            "class_recall": {
                label: round(report[label]["recall"], 4) for label in order
            },
            "confusion_labels": order,
            "confusion_matrix": confusion_matrix(
                actual, guessed, labels=order
            ).tolist(),
        }
    return results


def top_model_features(path: Path, count: int = 10) -> dict:
    """показывает наибольшие положительные коэффициенты каждого класса."""
    model = joblib.load(path)
    names = model.named_steps["tfidf"].get_feature_names_out()
    classifier = model.named_steps["classifier"]
    return {
        label: [str(names[i]) for i in coefficients.argsort()[-count:][::-1]]
        for label, coefficients in zip(classifier.classes_, classifier.coef_)
    }


def external_comparison(texts: list[str], labels: list[str], root: Path) -> dict:
    """сопоставляет варианты на новых PDF без использования их при обучении."""
    cases = build_case_pdfs(load_corpus(DEFAULT_CORPUS), root)
    extractor = PdfTextExtractor()
    samples = []
    for case in cases:
        extracted = extractor.extract(case["pdf_path"].read_bytes())
        if extracted["requires_ocr"] or not extracted["has_text"]:
            continue
        samples.append((case["id"], case["label"], extracted["text"]))
    known = [sample for sample in samples if sample[1] != "OTHER"]
    result = {}
    for name, model in candidate_pipelines().items():
        model.fit(texts, labels)
        guesses = model.predict([sample[2] for sample in samples])
        confidences = model.predict_proba([sample[2] for sample in samples]).max(axis=1)
        outcomes = [
            (case_id, expected, str(guess), float(confidence))
            for (case_id, expected, _), guess, confidence in zip(
                samples, guesses, confidences
            )
        ]
        known_outcomes = [outcome for outcome in outcomes if outcome[1] != "OTHER"]
        result[name] = {
            "evaluated": len(outcomes),
            "known_total": len(known),
            "known_correct": sum(
                actual == guess for _, actual, guess, _ in known_outcomes
            ),
            "prolongation_correct": sum(
                actual == guess == "AMENDMENT_PROLONGATION"
                for _, actual, guess, _ in known_outcomes
            ),
            "accepted_at_0_80": sum(
                confidence >= CONFIDENCE_THRESHOLD for _, _, _, confidence in outcomes
            ),
            "wrong_accepted": sum(
                confidence >= CONFIDENCE_THRESHOLD and actual != guess
                for _, actual, guess, confidence in outcomes
            ),
            "errors": [
                {
                    "case_id": case_id,
                    "expected": actual,
                    "predicted": guess,
                    "confidence": round(confidence, 4),
                }
                for case_id, actual, guess, confidence in outcomes
                if actual != guess
            ],
        }
    return result


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--output",
        type=Path,
        default=Path("docs/classifier-research-results-2026-12-22.json"),
    )
    parser.add_argument("--external-root", type=Path, default=DEFAULT_ROOT)
    parser.add_argument("--skip-external", action="store_true")
    args = parser.parse_args()
    texts, labels, families = load_dataset()
    result = {
        "dataset_sha256": hashlib.sha256(DATASET_PATH.read_bytes()).hexdigest(),
        "model_sha256": hashlib.sha256(MODEL_PATH.read_bytes()).hexdigest(),
        "training_config_sha256": hashlib.sha256(
            (
                Path(__file__).resolve().parents[1] / "config" / "training.json"
            ).read_bytes()
        ).hexdigest(),
        "deployed_model": "word_v4",
        "selection_note": (
            "Сравнение на учебных семействах носит исследовательский характер; "
            "оно не меняет действующую модель и не заменяет оценку на новых документах."
        ),
        "samples": len(texts),
        "template_families": len(set(families)),
        "class_counts": {label: labels.count(label) for label in sorted(set(labels))},
        "comparison": grouped_comparison(texts, labels, families),
        "selected_model_top_positive_terms": top_model_features(MODEL_PATH),
    }
    if not args.skip_external:
        result["external_exploratory_comparison"] = external_comparison(
            texts, labels, args.external_root
        )
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(
        json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    print(
        json.dumps(
            {"samples": result["samples"], "comparison": result["comparison"]},
            ensure_ascii=True,
            indent=2,
        )
    )


if __name__ == "__main__":
    main()
