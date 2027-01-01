from pathlib import Path
import re
import hashlib
import json

import joblib

from app.services.document_form_guard import detect_unsupported_form


MODEL_PATH = (
    Path(__file__)
    .resolve()
    .parents[2]
    / "models"
    / "document_classifier.joblib"
)

MODEL_VERSION = "tfidf-logreg-v4"
CONFIDENCE_THRESHOLD = 0.80


def resolve_model_location(models_dir: Path | None = None) -> tuple[Path, str]:
    """читает активную версию и проверяет артефакт до его загрузки."""
    models_dir = models_dir or MODEL_PATH.parent
    manifest = models_dir / "active-model.json"
    if not manifest.exists():
        return models_dir / MODEL_PATH.name, MODEL_VERSION
    data = json.loads(manifest.read_text(encoding="utf-8"))
    version = data.get("model_version", "")
    relative = data.get("model_path", "")
    if (not re.fullmatch(r"[a-zA-Z0-9][a-zA-Z0-9._-]{0,79}", version)
            or relative != f"releases/{version}.joblib"):
        raise ValueError("Некорректный путь или версия активной модели")
    path = models_dir / "releases" / f"{version}.joblib"
    if not path.is_file():
        raise ValueError("Артефакт активной модели не найден")
    digest = hashlib.sha256(path.read_bytes()).hexdigest()
    if digest != data.get("model_sha256"):
        raise ValueError("Контрольная сумма активной модели не совпадает")
    return path, version


class DocumentClassifier:
    """загружает обученную TF-IDF-модель и определяет тип документа с вероятностями."""

    def __init__(self) -> None:
        """загружает сохранённую модель классификации из каталога models."""
        model_path, self.model_version = resolve_model_location()
        if not model_path.exists():
            raise RuntimeError(
                f"Модель не найдена: {model_path}"
            )

        self.model = joblib.load(model_path)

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

        unsupported_form = detect_unsupported_form(cleaned_text)
        if unsupported_form:
            return {
                "document_type": "OTHER",
                # четыре вероятности модели не являются вероятностью класса OTHER.
                "confidence": None,
                "review_required": True,
                "model_version": self.model_version,
                "probabilities": class_probabilities,
                "explanation": {
                    "method": "document_form_guard",
                    **unsupported_form,
                    "base_prediction": predicted_type,
                },
            }

        return {
            "document_type": predicted_type,
            "confidence": confidence,
            "review_required":
                confidence < CONFIDENCE_THRESHOLD,
            "model_version": self.model_version,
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
