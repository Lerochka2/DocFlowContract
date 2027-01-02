"""измеряет время извлечения текста и классификации открытых PDF без сетевых этапов."""

import argparse
import hashlib
import json
import platform
import statistics
import time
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
from scripts.public_classifier_evaluation import build_case_pdfs, load_corpus


def benchmark(cases: list[dict], repeats: int) -> dict:
    """повторяет весь локальный путь PDF → текст → тип для каждого случая."""
    if not 1 <= repeats <= 20:
        raise ValueError("repeats must be between 1 and 20")
    extractor = PdfTextExtractor()
    classifier = DocumentClassifier()
    samples = {case["id"]: [] for case in cases}
    statuses = {}
    payloads = {case["id"]: case["pdf_path"].read_bytes() for case in cases}

    for _ in range(repeats):
        for case in cases:
            started = time.perf_counter_ns()
            extracted = extractor.extract(payloads[case["id"]])
            if extracted["has_text"] and not extracted["requires_ocr"]:
                classifier.classify(extracted["text"])
            elapsed_ms = (time.perf_counter_ns() - started) / 1_000_000
            samples[case["id"]].append(round(elapsed_ms, 3))
            statuses[case["id"]] = {
                "ocr_used": extracted["ocr_used"],
                "incomplete_text": extracted["requires_ocr"]
                or not extracted["has_text"],
            }

    rows = []
    for case in cases:
        durations = samples[case["id"]]
        rows.append(
            {
                "case_id": case["id"],
                "pdf_sha256": case["pdf_sha256"],
                "pages": case["pages"],
                **statuses[case["id"]],
                "samples_ms": durations,
                "median_ms": round(statistics.median(durations), 3),
                "min_ms": min(durations),
                "max_ms": max(durations),
            }
        )

    return {
        "measured_at_utc": datetime.now(timezone.utc).isoformat(),
        "python": platform.python_version(),
        "pymupdf": pymupdf.VersionBind,
        "scikit_learn": sklearn.__version__,
        "model_version": MODEL_VERSION,
        "model_sha256": hashlib.sha256(MODEL_PATH.read_bytes()).hexdigest(),
        "repeats": repeats,
        "scope": "local_pdf_text_extraction_ocr_if_needed_and_classification",
        "excluded": [
            "model_initialization",
            "pdf_disk_read",
            "http",
            "java",
            "database",
            "user_actions",
        ],
        "cases": rows,
        "median_of_case_medians_ms": round(
            statistics.median(row["median_ms"] for row in rows), 3
        ),
    }


def main() -> None:
    """загружает зафиксированные PDF и сохраняет измерение без текста файлов."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--corpus", type=Path, required=True)
    parser.add_argument("--root", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--repeats", type=int, default=5)
    args = parser.parse_args()
    cases = build_case_pdfs(load_corpus(args.corpus), args.root)
    result = benchmark(cases, args.repeats)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(
        json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    print(f"Measured {len(cases)} PDF cases × {args.repeats} repetitions")
    print(f"Median of case medians: {result['median_of_case_medians_ms']} ms")


if __name__ == "__main__":
    main()
