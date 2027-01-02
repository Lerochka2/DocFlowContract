"""оценивает новые обезличенные PDF и фактическое время работы без сохранения текста."""

import argparse
import csv
import hashlib
import json
import re
import statistics
import time
import math
from datetime import datetime, timezone
from pathlib import Path

import pymupdf
import sklearn

from app.services.document_classifier import (
    DocumentClassifier,
    MODEL_PATH,
    MODEL_VERSION,
)
from app.services.pdf_text_extractor import PdfTextExtractor
from app.services.text_quality import detect_text_quality_anomalies


SERVICE_ROOT = Path(__file__).resolve().parents[1]
PROJECT_ROOT = (
    SERVICE_ROOT.parent if SERVICE_ROOT.name == "ai-service" else SERVICE_ROOT
)
LABELS = ("CONTRACT", "AMENDMENT_CHANGE", "AMENDMENT_PROLONGATION", "APPENDIX")
ALL_LABELS = (*LABELS, "OTHER")
FIELDS = (
    "case_id",
    "pdf_filename",
    "pdf_sha256",
    "anonymized",
    "source_group",
    "label_1",
    "label_2",
    "label_reviewer_1",
    "label_reviewer_2",
    "manual_seconds",
    "assisted_seconds",
    "manual_reviewer",
    "assisted_reviewer",
)
SAFE_ID = re.compile(r"[a-zA-Z0-9_-]+\Z")
SHA256 = re.compile(r"[a-f0-9]{64}\Z")
MAX_PDF_BYTES = 20 * 1024 * 1024


def require_external_study_path(path: Path) -> None:
    """не допускает сохранения рабочих PDF и журналов внутри Git-проекта."""
    if path.resolve().is_relative_to(PROJECT_ROOT.resolve()):
        raise ValueError(f"Study files must stay outside project: {path}")


def digest(payload: bytes) -> str:
    """вычисляет контрольную сумму PDF, не сохраняя его содержимое в отчёт."""
    return hashlib.sha256(payload).hexdigest()


def prepare_manifest(pdf_root: Path, manifest_path: Path) -> int:
    """создаёт локальный журнал для проверки обезличивания и двойной разметки."""
    if manifest_path.exists():
        raise FileExistsError(f"Manifest already exists: {manifest_path}")
    files = sorted(pdf_root.glob("*.pdf"))
    if not files:
        raise ValueError("No PDF files found")
    rows = []
    for number, path in enumerate(files, 1):
        payload = path.read_bytes()
        if not payload.startswith(b"%PDF-") or len(payload) > MAX_PDF_BYTES:
            raise ValueError(f"Invalid or oversized PDF: {path.name}")
        row = dict.fromkeys(FIELDS, "")
        row.update(
            case_id=f"case_{number:03d}",
            pdf_filename=path.name,
            pdf_sha256=digest(payload),
        )
        rows.append(row)
    manifest_path.parent.mkdir(parents=True, exist_ok=True)
    with manifest_path.open("w", encoding="utf-8-sig", newline="") as stream:
        writer = csv.DictWriter(stream, fieldnames=FIELDS)
        writer.writeheader()
        for row in rows:
            writer.writerow(row)
    return len(files)


def _known_experiment_hashes() -> set[str]:
    """находит точные копии старых демонстрационных и публичных PDF."""
    course_root = PROJECT_ROOT.parent
    roots = (
        course_root / "04 Демонстрация" / "Документы для загрузки",
        course_root / "PDF для загрузки",
        course_root / "DocFlow_public_eval_2026-12-22" / "sources",
        course_root / "DocFlow_public_eval_2026-12-22" / "cases",
        course_root / "DocFlow_public_eval_2026-12-22" / "candidates",
        course_root / "DocFlow_public_eval_belarus_2026-12-22" / "sources",
        course_root / "DocFlow_public_eval_belarus_2026-12-22" / "cases",
        PROJECT_ROOT / "storage",
        SERVICE_ROOT / "examples",
        PROJECT_ROOT / "frontend" / "e2e" / "fixtures",
    )
    return {
        digest(path.read_bytes())
        for root in roots
        if root.exists()
        for path in root.glob("*.pdf")
    }


def _seconds(value: str, field: str, case_id: str) -> float | None:
    if not value.strip():
        return None
    try:
        seconds = float(value.replace(",", "."))
    except ValueError as error:
        raise ValueError(f"Invalid {field} for {case_id}") from error
    if not 0 < seconds <= 14400:
        raise ValueError(f"Invalid {field} for {case_id}")
    return seconds


def wilson_interval_95(successes: int, total: int) -> dict[str, float] | None:
    """оценивает неопределённость доли, не превращая маленькую выборку в 100 %."""
    if total == 0:
        return None
    z = 1.959963984540054
    proportion = successes / total
    denominator = 1 + z * z / total
    centre = (proportion + z * z / (2 * total)) / denominator
    margin = (
        z
        * math.sqrt(proportion * (1 - proportion) / total + z * z / (4 * total * total))
        / denominator
    )
    return {
        "low": round(max(0.0, centre - margin), 4),
        "high": round(min(1.0, centre + margin), 4),
    }


def load_manifest(manifest_path: Path, pdf_root: Path) -> list[dict]:
    """отклоняет непроверенное обезличивание, подмену PDF и старые тестовые файлы."""
    root = pdf_root.resolve()
    known_hashes = _known_experiment_hashes()
    seen_ids, seen_hashes = set(), set()
    rows = []
    with manifest_path.open(encoding="utf-8-sig", newline="") as stream:
        reader = csv.DictReader(stream)
        if not reader.fieldnames or not set(FIELDS).issubset(reader.fieldnames):
            raise ValueError("Manifest columns are missing")
        for row in reader:
            case_id = row["case_id"]
            filename = row["pdf_filename"]
            if not SAFE_ID.fullmatch(case_id) or case_id in seen_ids:
                raise ValueError(f"Invalid or duplicate case_id: {case_id}")
            seen_ids.add(case_id)
            if (
                not filename.lower().endswith(".pdf")
                or filename in (".", "..")
                or "/" in filename
                or "\\" in filename
            ):
                raise ValueError(f"Invalid pdf_filename for {case_id}")
            path = (root / filename).resolve()
            if path.parent != root or not path.is_file():
                raise ValueError(f"Missing or unsafe PDF for {case_id}")
            payload = path.read_bytes()
            if not payload.startswith(b"%PDF-") or len(payload) > MAX_PDF_BYTES:
                raise ValueError(f"Invalid or oversized PDF for {case_id}")
            pdf_hash = digest(payload)
            if not SHA256.fullmatch(row["pdf_sha256"]) or pdf_hash != row["pdf_sha256"]:
                raise ValueError(f"SHA-256 mismatch for {case_id}")
            if pdf_hash in seen_hashes:
                raise ValueError(f"Duplicate PDF content for {case_id}")
            seen_hashes.add(pdf_hash)
            if pdf_hash in known_hashes:
                raise ValueError(f"Previously used demonstration/public PDF: {case_id}")
            if row["anonymized"].strip().lower() != "yes":
                raise ValueError(f"anonymized must be confirmed as yes for {case_id}")
            if not SAFE_ID.fullmatch(row["source_group"]):
                raise ValueError(f"Invalid source_group for {case_id}")
            for field in ("label_1", "label_2"):
                if row[field] and row[field] not in ALL_LABELS:
                    raise ValueError(f"Invalid {field} for {case_id}")
            for number in (1, 2):
                if row[f"label_{number}"] and not SAFE_ID.fullmatch(
                    row[f"label_reviewer_{number}"]
                ):
                    raise ValueError(f"Missing label reviewer {number} for {case_id}")
            if (
                row["label_1"]
                and row["label_2"]
                and row["label_reviewer_1"] == row["label_reviewer_2"]
            ):
                raise ValueError(
                    f"Two independent label reviewers required for {case_id}"
                )
            manual = _seconds(row["manual_seconds"], "manual_seconds", case_id)
            assisted = _seconds(row["assisted_seconds"], "assisted_seconds", case_id)
            if (manual is None) != (assisted is None):
                raise ValueError(f"Both timing values are required for {case_id}")
            if manual is not None and (
                not SAFE_ID.fullmatch(row["manual_reviewer"])
                or not SAFE_ID.fullmatch(row["assisted_reviewer"])
                or row["manual_reviewer"] == row["assisted_reviewer"]
            ):
                raise ValueError(
                    f"Two distinct reviewer IDs are required for timing {case_id}"
                )
            label_1, label_2 = row["label_1"], row["label_2"]
            label_status = (
                "agreed"
                if label_1 and label_1 == label_2
                else "disagreement"
                if label_1 and label_2
                else "missing"
            )
            rows.append(
                {
                    "case_id": case_id,
                    "pdf_path": path,
                    "pdf_sha256": pdf_hash,
                    "source_group": row["source_group"],
                    "expected": label_1 if label_status == "agreed" else None,
                    "label_status": label_status,
                    "manual_seconds": manual,
                    "assisted_seconds": assisted,
                    "manual_reviewer": row["manual_reviewer"],
                    "assisted_reviewer": row["assisted_reviewer"],
                }
            )
    if not rows:
        raise ValueError("Manifest is empty")
    return rows


def summarize_results(
    rows: list[dict],
    monthly_volume: int | None = None,
    hourly_cost_byn: float | None = None,
) -> dict:
    """считает точность и измеренную разницу времени, исключая спорные метки."""
    agreed = [row for row in rows if row["label_status"] == "agreed"]
    scored = [row for row in agreed if row["status"] == "ok"]
    known = [row for row in scored if row["expected"] in LABELS]
    known_end_to_end = [row for row in agreed if row["expected"] in LABELS]
    accepted = [row for row in scored if row["accepted"]]
    paired = [
        row
        for row in agreed
        if row["manual_seconds"] is not None
        and row["assisted_seconds"] is not None
        and row["manual_reviewer"] != row["assisted_reviewer"]
    ]
    mean_saved = (
        (
            sum(row["manual_seconds"] - row["assisted_seconds"] for row in paired)
            / len(paired)
        )
        if paired
        else None
    )
    per_class = {}
    for label in ALL_LABELS:
        actual = [row for row in agreed if row["expected"] == label]
        predicted = [row for row in scored if row["predicted"] == label]
        correct = sum(
            row["status"] == "ok" and row["predicted"] == label for row in actual
        )
        accepted_for_class = [row for row in actual if row["accepted"]]
        unsafe_for_class = sum(row["predicted"] != label for row in accepted_for_class)
        precision = correct / len(predicted) if predicted else 0.0
        recall = correct / len(actual) if actual else 0.0
        per_class[label] = {
            "support": len(actual),
            "correct": correct,
            "precision": round(precision, 4),
            "recall": round(recall, 4),
            "recall_interval_95": wilson_interval_95(correct, len(actual)),
            "auto_accepted": len(accepted_for_class),
            "unsafe_auto_accepted": unsafe_for_class,
            "unsafe_auto_acceptance_interval_95": wilson_interval_95(
                unsafe_for_class, len(accepted_for_class)
            ),
            "f1": round(2 * precision * recall / (precision + recall), 4)
            if precision + recall
            else 0.0,
        }
    effect = (
        round(mean_saved * monthly_volume / 3600 * hourly_cost_byn, 2)
        if mean_saved is not None
        and monthly_volume is not None
        and hourly_cost_byn is not None
        else None
    )
    source_groups = {}
    for source_group in sorted({row.get("source_group", "unknown") for row in rows}):
        group_rows = [
            row for row in rows if row.get("source_group", "unknown") == source_group
        ]
        labelled = [row for row in group_rows if row["label_status"] == "agreed"]
        group_scored = [row for row in labelled if row["status"] == "ok"]
        group_known = [row for row in group_scored if row["expected"] in LABELS]
        group_known_end_to_end = [row for row in labelled if row["expected"] in LABELS]
        group_accepted = [row for row in group_scored if row["accepted"]]
        source_groups[source_group] = {
            "total_cases": len(group_rows),
            "labelled_total": len(labelled),
            "known_total": len(group_known),
            "known_correct": sum(
                row["predicted"] == row["expected"] for row in group_known
            ),
            "known_end_to_end_total": len(group_known_end_to_end),
            "known_end_to_end_correct": sum(
                row["predicted"] == row["expected"] for row in group_known
            ),
            "auto_accepted": len(group_accepted),
            "unsafe_auto_accepted": sum(
                row["predicted"] != row["expected"] for row in group_accepted
            ),
        }
    known_correct = sum(row["predicted"] == row["expected"] for row in known)
    unsafe_accepted = sum(row["predicted"] != row["expected"] for row in accepted)
    other_accepted = [
        row for row in scored if row["expected"] == "OTHER" and row["accepted"]
    ]
    return {
        "total_cases": len(rows),
        "labelled_total": len(agreed),
        "label_disagreements": sum(
            row["label_status"] == "disagreement" for row in rows
        ),
        "labels_missing": sum(row["label_status"] == "missing" for row in rows),
        "incomplete_text": sum(row["status"] != "ok" for row in rows),
        "known_total": len(known),
        "known_correct": known_correct,
        "known_accuracy_interval_95": wilson_interval_95(known_correct, len(known)),
        "known_end_to_end_total": len(known_end_to_end),
        "known_end_to_end_correct": known_correct,
        "known_end_to_end_accuracy_interval_95": wilson_interval_95(
            known_correct, len(known_end_to_end)
        ),
        "other_total": sum(row["expected"] == "OTHER" for row in scored),
        "other_end_to_end_total": per_class["OTHER"]["support"],
        "other_auto_accepted": len(other_accepted),
        "other_unsafe_auto_accepted": sum(
            row["predicted"] != "OTHER" for row in other_accepted
        ),
        "auto_accepted": len(accepted),
        "unsafe_auto_accepted": unsafe_accepted,
        "unsafe_auto_acceptance_interval_95": wilson_interval_95(
            unsafe_accepted, len(accepted)
        ),
        "per_class": per_class,
        "by_source_group": source_groups,
        "paired_time_cases": len(paired),
        "mean_manual_seconds": round(
            sum(row["manual_seconds"] for row in paired) / len(paired), 2
        )
        if paired
        else None,
        "mean_assisted_seconds": round(
            sum(row["assisted_seconds"] for row in paired) / len(paired), 2
        )
        if paired
        else None,
        "mean_saved_seconds_per_case": round(mean_saved, 2)
        if mean_saved is not None
        else None,
        "monthly_volume": monthly_volume,
        "hourly_cost_byn": hourly_cost_byn,
        "gross_monthly_effect_byn": effect,
        "median_ai_processing_ms": round(
            statistics.median(row["processing_ms"] for row in rows), 2
        )
        if rows
        else None,
    }


def evaluate(
    pdf_root: Path,
    manifest_path: Path,
    monthly_volume: int | None = None,
    hourly_cost_byn: float | None = None,
) -> dict:
    """пропускает PDF через рабочие OCR и модель, измеряя только локальную работу AI."""
    cases = load_manifest(manifest_path, pdf_root)
    extractor = PdfTextExtractor()
    classifier = DocumentClassifier()
    rows = []
    for case in cases:
        started = time.perf_counter()
        try:
            extracted = extractor.extract(case["pdf_path"].read_bytes())
            result = (
                classifier.classify(extracted["text"])
                if extracted["has_text"]
                else None
            )
            incomplete = extracted["requires_ocr"] or not extracted["has_text"]
            quality_warnings = (
                detect_text_quality_anomalies(extracted["text"])
                if extracted["has_text"] and extracted["ocr_used"]
                else []
            )
            status = "incomplete_text" if incomplete else "ok"
        except ValueError:
            extracted = {"ocr_used": False, "page_count": None}
            result = None
            incomplete = True
            quality_warnings = []
            status = "processing_error"
        processing_ms = round((time.perf_counter() - started) * 1000, 2)
        rows.append(
            {
                "case_id": case["case_id"],
                "pdf_sha256": case["pdf_sha256"],
                "source_group": case["source_group"],
                "expected": case["expected"],
                "label_status": case["label_status"],
                "predicted": result["document_type"] if result else None,
                "confidence": round(result["confidence"], 4)
                if result and result["confidence"] is not None
                else None,
                "accepted": bool(
                    result
                    and not result["review_required"]
                    and not incomplete
                    and not quality_warnings
                ),
                "status": status,
                "quality_warning_count": len(quality_warnings),
                "ocr_used": extracted["ocr_used"],
                "page_count": extracted["page_count"],
                "processing_ms": processing_ms,
                "manual_seconds": case["manual_seconds"],
                "assisted_seconds": case["assisted_seconds"],
                "manual_reviewer": case["manual_reviewer"],
                "assisted_reviewer": case["assisted_reviewer"],
            }
        )
    return {
        "model_version": MODEL_VERSION,
        "model_sha256": digest(MODEL_PATH.read_bytes()),
        "pymupdf_version": pymupdf.VersionBind,
        "scikit_learn_version": sklearn.__version__,
        "evaluated_at_utc": datetime.now(timezone.utc).isoformat(),
        "summary": summarize_results(rows, monthly_volume, hourly_cost_byn),
        "cases": rows,
    }


def main() -> None:
    """создаёт локальный журнал или записывает обезличенный протокол проверки."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--pdf-root", type=Path, required=True)
    parser.add_argument("--manifest", type=Path, required=True)
    parser.add_argument("--prepare", action="store_true")
    parser.add_argument("--output", type=Path)
    parser.add_argument("--monthly-volume", type=int)
    parser.add_argument("--hourly-cost-byn", type=float)
    args = parser.parse_args()
    require_external_study_path(args.pdf_root)
    require_external_study_path(args.manifest)
    if args.output is not None:
        require_external_study_path(args.output)
    if args.prepare:
        print(f"Prepared {prepare_manifest(args.pdf_root, args.manifest)} entries")
        return
    if args.output is None:
        parser.error("--output is required for evaluation")
    if args.monthly_volume is not None and args.monthly_volume <= 0:
        parser.error("--monthly-volume must be positive")
    if args.hourly_cost_byn is not None and args.hourly_cost_byn <= 0:
        parser.error("--hourly-cost-byn must be positive")
    result = evaluate(
        args.pdf_root, args.manifest, args.monthly_volume, args.hourly_cost_byn
    )
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(
        json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    print(json.dumps(result["summary"], ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
