from pathlib import Path
import re

import joblib


MODEL_PATH = (
    Path(__file__)
    .resolve()
    .parents[2]
    / "models"
    / "document_classifier.joblib"
)

MODEL_VERSION = "tfidf-logreg-v4"
CONFIDENCE_THRESHOLD = 0.80


class DocumentClassifier:
    """загружает обученную TF-IDF-модель и определяет тип документа с вероятностями."""

    def __init__(self) -> None:
        """загружает сохранённую модель классификации из каталога models."""
        if not MODEL_PATH.exists():
            raise RuntimeError(
                f"Модель не найдена: {MODEL_PATH}"
            )

        self.model = joblib.load(MODEL_PATH)

    def classify(self, text: str) -> dict:
        """получает вероятности типов от модели и отмечает неуверенный прогноз."""
        cleaned_text = text.strip()

        if not cleaned_text:
            raise ValueError(
                "Текст документа отсутствует"
            )

        predicted_type = self.model.predict(
            [cleaned_text]
        )[0]

        probabilities = self.model.predict_proba(
            [cleaned_text]
        )[0]

        classes = self.model.classes_

        class_probabilities = {
            document_class: float(probability)
            for document_class, probability
            in zip(classes, probabilities)
        }

        confidence = float(
            class_probabilities[predicted_type]
        )

        return {
            "document_type": predicted_type,
            "confidence": confidence,
            "review_required":
                confidence < CONFIDENCE_THRESHOLD,
            "model_version": MODEL_VERSION,
            "probabilities": class_probabilities,
            "explanation": self._explain(
                cleaned_text, predicted_type, class_probabilities
            ),
        }

    def _explain(
        self, text: str, predicted_type: str, probabilities: dict[str, float]
    ) -> dict:
        """показывает вклад найденных TF-IDF-признаков против ближайшего класса."""
        vectorizer = self.model.named_steps["tfidf"]
        classifier = self.model.named_steps["classifier"]
        vector = vectorizer.transform([text]).tocsr()
        classes = list(self.model.classes_)
        winner = classes.index(predicted_type)
        runner = max(
            (index for index in range(len(classes)) if index != winner),
            key=lambda index: probabilities[classes[index]],
        )
        coefficients = classifier.coef_[winner] - classifier.coef_[runner]
        names = vectorizer.get_feature_names_out()
        supporting = []
        opposing = []
        preprocessor = vectorizer.build_preprocessor()
        stop_words = vectorizer.get_stop_words() or frozenset()
        tokens = []
        token_positions = {}
        for match in re.finditer(vectorizer.token_pattern, text):
            group = 1 if match.lastindex == 1 else 0
            word = preprocessor(match.group(group))
            if word in stop_words:
                continue
            token_positions.setdefault(word, []).append(len(tokens))
            tokens.append((word, match.start(group), match.end(group)))

        for index, value in zip(vector.indices, vector.data):
            contribution = float(value * coefficients[index])
            if abs(contribution) < 1e-8:
                continue
            term = str(names[index])
            words = term.split()
            position = next((position for position in token_positions.get(words[0], ())
                if tuple(token[0] for token in tokens[position:position + len(words)])
                == tuple(words)), None)
            if position is None:
                continue
            match_start = tokens[position][1]
            match_end = tokens[position + len(words) - 1][2]
            start = max(0, match_start - 52)
            end = min(len(text), match_end + 52)
            evidence = {
                "term": term,
                "contribution": round(contribution, 6),
                "before": text[start:match_start],
                "match": text[match_start:match_end],
                "after": text[match_end:end],
                "excerpt": text[start:end],
            }
            if contribution > 0:
                supporting.append(evidence)
            else:
                opposing.append(evidence)

        supporting.sort(key=lambda item: item["contribution"], reverse=True)
        opposing.sort(key=lambda item: item["contribution"])
        return {
            "method": "tfidf_logreg_margin",
            "compared_with": classes[runner],
            "supporting": supporting[:5],
            "opposing": opposing[:3],
        }
