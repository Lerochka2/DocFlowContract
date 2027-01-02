"""готовит проверенную обратную связь и управляет кандидатами классификатора.

в репозиторий не записываются тексты из рабочих документов. этап review требует
ручной проверки обезличивания; этап compare использует отдельную выборку, которая
не участвовала в обучении. активация выполняется только явной командой оператора.
"""

import argparse
import csv
import hashlib
import json
import re
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path

import joblib

from app.services.document_classifier import (
    CONFIDENCE_THRESHOLD,
    MODEL_PATH,
    MODEL_VERSION,
    resolve_model_location,
)
from scripts.train_model import build_pipeline, load_dataset


LABELS = ("CONTRACT", "AMENDMENT_CHANGE", "AMENDMENT_PROLONGATION", "APPENDIX")
EVALUATION_LABELS = (*LABELS, "OTHER")
VERSION_PATTERN = re.compile(r"^[a-zA-Z0-9][a-zA-Z0-9._-]{0,79}$")
EMAIL_PATTERN = re.compile(r"\b[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}\b", re.I)
PHONE_PATTERN = re.compile(
    r"(?<!\d)(?:\+?375|8)[\s()-]*(?:17|25|29|33|44)[\s()-]*\d{3}[\s()-]*\d{2}[\s()-]*\d{2}(?!\d)"
)
IBAN_PATTERN = re.compile(r"\bBY\d{2}(?:[\s-]*[A-Z0-9]){24}\b", re.I)
LONG_NUMBER_PATTERN = re.compile(r"(?<!\d)\d(?:[\s-]*\d){15,}(?!\d)")


@dataclass(frozen=True)
class ReviewSample:
    feedback_id: int | None
    group_id: str
    label: str
    text: str


def _sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def _text_sha(text: str) -> str:
    return hashlib.sha256(" ".join(text.casefold().split()).encode("utf-8")).hexdigest()


def redact_sensitive(text: str) -> str:
    """маскирует типовые идентификаторы, но не заменяет проверку человеком."""
    for pattern, replacement in (
        (EMAIL_PATTERN, "[EMAIL]"),
        (PHONE_PATTERN, "[PHONE]"),
        (IBAN_PATTERN, "[ACCOUNT]"),
        (LONG_NUMBER_PATTERN, "[LONG_NUMBER]"),
    ):
        text = pattern.sub(replacement, text)
    return text


def _checked_text(row: dict, row_name: str) -> str:
    if row.get("privacy_reviewed", "").strip().lower() != "yes":
        raise ValueError(
            f"{row_name}: privacy_reviewed должен быть yes после ручной проверки"
        )
    text = row.get("text_redacted", "").strip()
    if len(text) < 30:
        raise ValueError(f"{row_name}: слишком короткий проверенный текст")
    if redact_sensitive(text) != text:
        raise ValueError(
            f"{row_name}: найдены идентификаторы; обезличьте и повторно проверьте текст"
        )
    return text


def load_reviewed_feedback(export_path: Path, review_path: Path) -> list[ReviewSample]:
    """связывает разметку специалиста с вручную обезличенными текстами."""
    exported = json.loads(export_path.read_text(encoding="utf-8"))
    if not isinstance(exported, list):
        raise ValueError("Экспорт обратной связи должен быть списком JSON")
    indexed = {int(row["id"]): row for row in exported}
    if len(indexed) != len(exported):
        raise ValueError("Повторяющиеся идентификаторы обратной связи")
    samples = []
    used_ids = set()
    with review_path.open("r", encoding="utf-8-sig", newline="") as file:
        for row in csv.DictReader(file):
            feedback_id = int(row["feedback_id"])
            if feedback_id in used_ids or feedback_id not in indexed:
                raise ValueError(f"Неизвестный или повторный feedback_id {feedback_id}")
            used_ids.add(feedback_id)
            reference = indexed[feedback_id]
            label = row.get("label", "").strip()
            if label != reference["finalType"] or label not in LABELS:
                raise ValueError(
                    f"{feedback_id}: метка не совпадает с решением специалиста"
                )
            group_id = row.get("group_id", "").strip()
            if not group_id:
                raise ValueError(
                    f"{feedback_id}: укажите семейство похожих документов group_id"
                )
            text = _checked_text(row, str(feedback_id))
            samples.append(ReviewSample(feedback_id, group_id, label, text))
    if not samples:
        raise ValueError("Нет проверенных примеров обратной связи")
    return samples


def load_independent_evaluation(path: Path) -> list[ReviewSample]:
    """читает отдельную контрольную подборку, включая неподдерживаемый тип OTHER."""
    samples = []
    with path.open("r", encoding="utf-8-sig", newline="") as file:
        for index, row in enumerate(csv.DictReader(file), 2):
            label = row.get("label", "").strip()
            group_id = row.get("group_id", "").strip()
            if label not in EVALUATION_LABELS or not group_id:
                raise ValueError(f"Строка {index}: нужен допустимый label и group_id")
            if row.get("source_kind", "").strip() != "target_workflow":
                raise ValueError(
                    f"Строка {index}: контроль должен быть из целевого потока"
                )
            samples.append(
                ReviewSample(None, group_id, label, _checked_text(row, str(index)))
            )
    if not samples:
        raise ValueError("Контрольная подборка пуста")
    return samples


def ensure_disjoint(
    train: list[ReviewSample],
    evaluation: list[ReviewSample],
    synthetic_texts: list[str],
) -> None:
    """не допускает повторов текста и семейств между обучением и контролем."""
    train_groups = {sample.group_id for sample in train}
    eval_groups = {sample.group_id for sample in evaluation}
    if train_groups & eval_groups:
        raise ValueError("Семейства обучающей и контрольной подборок пересекаются")
    train_hashes = {_text_sha(text) for text in synthetic_texts}
    train_hashes.update(_text_sha(sample.text) for sample in train)
    if train_hashes & {_text_sha(sample.text) for sample in evaluation}:
        raise ValueError("Контрольный текст уже встречается в обучении")


def _prediction(model, text: str) -> tuple[str, float]:
    probabilities = model.predict_proba([text])[0]
    winner = max(range(len(probabilities)), key=lambda i: probabilities[i])
    return str(model.classes_[winner]), float(probabilities[winner])


def _summarize(model, samples: list[ReviewSample | dict]) -> dict:
    per_class = {
        label: {"support": 0, "correct": 0, "accepted": 0, "wrong_auto_accepted": 0}
        for label in EVALUATION_LABELS
    }
    predicted_count = {label: 0 for label in LABELS}
    unsafe = correct_accepted = 0
    for sample in samples:
        expected = sample.label if isinstance(sample, ReviewSample) else sample["label"]
        text = sample.text if isinstance(sample, ReviewSample) else sample["text"]
        predicted, confidence = _prediction(model, text)
        if predicted not in LABELS or expected not in EVALUATION_LABELS:
            raise ValueError("Неподдерживаемая метка модели или контроля")
        accepted = confidence >= CONFIDENCE_THRESHOLD
        row = per_class[expected]
        row["support"] += 1
        row["accepted"] += int(accepted)
        predicted_count[predicted] += 1
        correct = (not accepted) if expected == "OTHER" else predicted == expected
        row["correct"] += int(correct)
        wrong_accepted = accepted and expected != predicted
        row["wrong_auto_accepted"] += int(wrong_accepted)
        unsafe += int(wrong_accepted)
        correct_accepted += int(accepted and predicted == expected)
    macro_f1 = 0.0
    for label in EVALUATION_LABELS:
        row = per_class[label]
        row["recall"] = (
            round(row["correct"] / row["support"], 4) if row["support"] else 0.0
        )
        if label != "OTHER":
            row["precision"] = (
                round(row["correct"] / predicted_count[label], 4)
                if predicted_count[label]
                else 0.0
            )
            precision, recall = row["precision"], row["recall"]
            row["f1"] = (
                round(2 * precision * recall / (precision + recall), 4)
                if precision + recall
                else 0.0
            )
            macro_f1 += row["f1"] / len(LABELS)
    return {
        "per_class": per_class,
        "macro_f1": round(macro_f1, 4),
        "unsafe_auto_accepted": unsafe,
        "correct_auto_accepted": correct_accepted,
        "total": len(samples),
    }


def compare_models(
    baseline, candidate, samples: list[ReviewSample | dict], min_per_class: int = 10
) -> dict:
    """сравнивает модели на одних независимых данных и формирует блокирующий вердикт."""
    baseline_result = _summarize(baseline, samples)
    candidate_result = _summarize(candidate, samples)
    reasons = []
    for label in EVALUATION_LABELS:
        base = baseline_result["per_class"][label]
        new = candidate_result["per_class"][label]
        if new["support"] < min_per_class:
            reasons.append(f"{label}: менее {min_per_class} независимых примеров")
        if label != "OTHER" and new["recall"] < base["recall"]:
            reasons.append(f"{label}: снизилась полнота")
    if (
        candidate_result["unsafe_auto_accepted"]
        > baseline_result["unsafe_auto_accepted"]
    ):
        reasons.append("ошибочных автопринятий стало больше")
    if candidate_result["macro_f1"] < baseline_result["macro_f1"]:
        reasons.append("macro-F1 снизилась")
    if (
        candidate_result["macro_f1"] == baseline_result["macro_f1"]
        and candidate_result["correct_auto_accepted"]
        <= baseline_result["correct_auto_accepted"]
    ):
        reasons.append("улучшение на независимых данных не показано")
    return {
        "eligible": not reasons,
        "reasons": reasons,
        "baseline": baseline_result,
        "candidate": candidate_result,
        "confidence_threshold": CONFIDENCE_THRESHOLD,
    }


def prepare_candidate(
    export_path: Path,
    review_path: Path,
    evaluation_path: Path,
    version: str,
    candidate_path: Path,
    report_path: Path,
    min_per_class: int = 10,
) -> dict:
    """обучает отдельный артефакт и сравнивает с действующей моделью без замены."""
    if not VERSION_PATTERN.fullmatch(version) or version == MODEL_VERSION:
        raise ValueError("Некорректная или уже действующая версия кандидата")
    if min_per_class < 10:
        raise ValueError(
            "Для проверки нужно минимум 10 документов каждого типа, включая OTHER"
        )
    if candidate_path.exists() or report_path.exists():
        raise FileExistsError("Артефакт кандидата или отчёт уже существует")
    reviewed = load_reviewed_feedback(export_path, review_path)
    evaluation = load_independent_evaluation(evaluation_path)
    synthetic_texts, synthetic_labels, _ = load_dataset()
    ensure_disjoint(reviewed, evaluation, synthetic_texts)
    candidate = build_pipeline()
    candidate.fit(
        synthetic_texts + [sample.text for sample in reviewed],
        synthetic_labels + [sample.label for sample in reviewed],
    )
    baseline_path, baseline_version = resolve_model_location()
    baseline = joblib.load(baseline_path)
    report = compare_models(baseline, candidate, evaluation, min_per_class)
    candidate_path.parent.mkdir(parents=True, exist_ok=True)
    report_path.parent.mkdir(parents=True, exist_ok=True)
    joblib.dump(candidate, candidate_path)
    report.update(
        {
            "candidate_version": version,
            "candidate_sha256": _sha(candidate_path),
            "baseline_version": baseline_version,
            "baseline_sha256": _sha(baseline_path),
            "feedback_export_sha256": _sha(export_path),
            "reviewed_feedback_sha256": _sha(review_path),
            "evaluation_sha256": _sha(evaluation_path),
            "reviewed_feedback_count": len(reviewed),
            "evaluation_group_count": len({sample.group_id for sample in evaluation}),
            "min_per_class": min_per_class,
            "created_at": datetime.now(timezone.utc).isoformat(),
        }
    )
    report_path.write_text(
        json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    return report


def _audit(path: Path, event: dict) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("a", encoding="utf-8") as file:
        file.write(
            json.dumps(
                {"at": datetime.now(timezone.utc).isoformat(), **event},
                ensure_ascii=False,
            )
            + "\n"
        )


def _restore_manifest(manifest_path: Path, previous_bytes: bytes | None) -> None:
    if previous_bytes is None:
        manifest_path.unlink(missing_ok=True)
    else:
        temporary = manifest_path.with_suffix(".tmp")
        temporary.write_bytes(previous_bytes)
        temporary.replace(manifest_path)


def activate_candidate(
    report_path: Path,
    candidate_path: Path,
    manifest_path: Path,
    audit_path: Path,
    operator: str,
    evaluation_path: Path,
    baseline_path: Path | None = None,
) -> None:
    """явно включает только кандидата, прошедшего контроль, и сохраняет откат."""
    report = json.loads(report_path.read_text(encoding="utf-8"))
    if not report.get("eligible") or report.get("reasons"):
        raise ValueError("Кандидат не прошёл независимую проверку")
    version = report.get("candidate_version", "")
    if not VERSION_PATTERN.fullmatch(version) or candidate_path.stem != version:
        raise ValueError("Версия кандидата не совпадает с артефактом")
    if _sha(candidate_path) != report.get("candidate_sha256"):
        raise ValueError("Контрольная сумма кандидата не совпадает с отчётом")
    if baseline_path is None:
        baseline_path, baseline_version = resolve_model_location(manifest_path.parent)
    else:
        baseline_version = MODEL_VERSION
    if report.get("baseline_version") != baseline_version:
        raise ValueError("Базовая версия изменилась после оценки кандидата")
    if _sha(evaluation_path) != report.get("evaluation_sha256") or _sha(
        baseline_path
    ) != report.get("baseline_sha256"):
        raise ValueError("Контрольная сумма выборки или базовой модели не совпадает")
    minimum = int(report.get("min_per_class", 0))
    if minimum < 10:
        raise ValueError("Отчёт не соответствует минимальному объёму контроля")
    evaluation = load_independent_evaluation(evaluation_path)
    checked = compare_models(
        joblib.load(baseline_path), joblib.load(candidate_path), evaluation, minimum
    )
    for field in (
        "eligible",
        "reasons",
        "baseline",
        "candidate",
        "confidence_threshold",
    ):
        if checked[field] != report.get(field):
            raise ValueError("Отчёт не соответствует повторной проверке моделей")
    models_dir = manifest_path.parent.resolve()
    if candidate_path.resolve().parent != (models_dir / "releases").resolve():
        raise ValueError("Кандидат должен находиться в models/releases")
    if not operator.strip():
        raise ValueError("Требуется оператор и контрольная выборка")
    previous_bytes = manifest_path.read_bytes() if manifest_path.exists() else None
    previous = json.loads(previous_bytes) if previous_bytes is not None else None
    current = {
        "model_version": version,
        "model_path": f"releases/{candidate_path.name}",
        "model_sha256": report["candidate_sha256"],
        "evaluation_sha256": report["evaluation_sha256"],
        "report_sha256": _sha(report_path),
        "previous": previous,
    }
    temporary = manifest_path.with_suffix(".tmp")
    temporary.write_text(
        json.dumps(current, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    temporary.replace(manifest_path)
    try:
        _audit(
            audit_path,
            {
                "action": "activate",
                "operator": operator.strip(),
                "from_version": previous["model_version"]
                if previous
                else MODEL_VERSION,
                "to_version": version,
                "report_sha256": current["report_sha256"],
            },
        )
    except OSError:
        _restore_manifest(manifest_path, previous_bytes)
        raise


def rollback_model(manifest_path: Path, audit_path: Path, operator: str) -> None:
    """возвращает предыдущий артефакт; при первом откате снова действует v4."""
    if not manifest_path.exists() or not operator.strip():
        raise ValueError("Нет активного кандидата или не указан оператор")
    active = json.loads(manifest_path.read_text(encoding="utf-8"))
    active_bytes = manifest_path.read_bytes()
    previous = active.get("previous")
    if previous is None:
        manifest_path.unlink()
    else:
        temporary = manifest_path.with_suffix(".tmp")
        temporary.write_text(
            json.dumps(previous, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
        )
        temporary.replace(manifest_path)
    try:
        _audit(
            audit_path,
            {
                "action": "rollback",
                "operator": operator.strip(),
                "from_version": active["model_version"],
                "to_version": previous["model_version"] if previous else MODEL_VERSION,
            },
        )
    except OSError:
        _restore_manifest(manifest_path, active_bytes)
        raise


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    prepare = commands.add_parser(
        "prepare", help="обучить и оценить отдельного кандидата"
    )
    prepare.add_argument("--feedback-export", type=Path, required=True)
    prepare.add_argument("--reviewed-feedback", type=Path, required=True)
    prepare.add_argument("--evaluation", type=Path, required=True)
    prepare.add_argument("--version", required=True)
    prepare.add_argument("--report", type=Path, required=True)
    prepare.add_argument("--min-per-class", type=int, default=10)
    for name in ("activate", "rollback"):
        command = commands.add_parser(name)
        command.add_argument("--operator", required=True)
        command.add_argument("--audit", type=Path, required=True)
        if name == "activate":
            command.add_argument("--report", type=Path, required=True)
            command.add_argument("--version", required=True)
            command.add_argument("--evaluation", type=Path, required=True)
    args = parser.parse_args()
    models = MODEL_PATH.parent
    manifest = models / "active-model.json"
    if args.command == "prepare":
        result = prepare_candidate(
            args.feedback_export,
            args.reviewed_feedback,
            args.evaluation,
            args.version,
            models / "releases" / f"{args.version}.joblib",
            args.report,
            args.min_per_class,
        )
        print(
            json.dumps(
                {
                    "eligible": result["eligible"],
                    "reasons": result["reasons"],
                    "report": str(args.report),
                },
                ensure_ascii=False,
            )
        )
    elif args.command == "activate":
        activate_candidate(
            args.report,
            models / "releases" / f"{args.version}.joblib",
            manifest,
            args.audit,
            args.operator,
            args.evaluation,
        )
        print(
            "Модель включена. Перезапустите AI-сервис; прежняя версия доступна для отката."
        )
    else:
        rollback_model(manifest, args.audit, args.operator)
        print("Предыдущая модель восстановлена. Перезапустите AI-сервис.")


if __name__ == "__main__":
    main()
