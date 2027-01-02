"""проверяет классификатор на открытых PDF, не добавляя их в обучение."""

import argparse
import hashlib
import json
import random
import re
from pathlib import Path
from urllib.parse import urlparse
from urllib.request import Request, urlopen

import pymupdf

from app.services.document_classifier import DocumentClassifier
from app.services.pdf_text_extractor import PdfTextExtractor


SERVICE_ROOT = Path(__file__).resolve().parents[1]
DEFAULT_CORPUS = SERVICE_ROOT / "data" / "public_eval_corpus.json"
DEFAULT_ROOT = SERVICE_ROOT.parent.parent / "DocFlow_public_eval_2026-12-22"
KNOWN_LABELS = ("CONTRACT", "AMENDMENT_CHANGE", "AMENDMENT_PROLONGATION", "APPENDIX")
MAX_SOURCE_BYTES = 20 * 1024 * 1024
SAFE_ID = re.compile(r"[a-z0-9_]+\Z")
SAFE_FILENAME = re.compile(r"[a-zA-Z0-9_.-]+\.pdf\Z")
SHA256 = re.compile(r"[a-f0-9]{64}\Z")
OCR_CONFUSABLES = str.maketrans({"о": "0", "а": "a", "е": "e", "с": "c", "р": "p"})


def digest(payload: bytes) -> str:
    """считает SHA-256 для проверки неизменности опубликованного PDF."""
    return hashlib.sha256(payload).hexdigest()


def load_corpus(path: Path) -> dict:
    """проверяет адреса, страницы и эталонные метки внешнего набора."""
    corpus = json.loads(path.read_text(encoding="utf-8"))
    sources = {}
    for source in corpus["sources"]:
        source_id = source["id"]
        filename = source["filename"]
        if not SAFE_ID.fullmatch(source_id) or source_id in sources:
            raise ValueError(f"Invalid or duplicate source: {source_id}")
        if not SAFE_FILENAME.fullmatch(filename) or filename.startswith("."):
            raise ValueError(f"Unsafe PDF filename: {filename}")
        if not SHA256.fullmatch(source["sha256"]):
            raise ValueError(f"Invalid SHA-256 for {source_id}")
        if urlparse(source["url"]).scheme != "https":
            raise ValueError(f"Source must use HTTPS: {source_id}")
        if not source["publisher"].strip():
            raise ValueError(f"Missing publisher: {source_id}")
        sources[source_id] = source

    case_ids = set()
    for case in corpus["cases"]:
        case_id = case["id"]
        if not SAFE_ID.fullmatch(case_id) or case_id in case_ids:
            raise ValueError(f"Invalid or duplicate case: {case_id}")
        case_ids.add(case_id)
        if case["source"] not in sources:
            raise ValueError(f"Unknown source for {case_id}")
        pages = case["pages"]
        if (
            not isinstance(pages, list)
            or len(pages) != 2
            or not all(isinstance(number, int) and number > 0 for number in pages)
            or pages[0] > pages[1]
        ):
            raise ValueError(f"Invalid page range for {case_id}")
        if case["label"] not in (*KNOWN_LABELS, "OTHER"):
            raise ValueError(f"Invalid label for {case_id}")
        if not case["form"].strip():
            raise ValueError(f"Missing document form for {case_id}")
    return corpus


def reject_reference_overlap(corpus: dict, reference_paths: list[Path]) -> None:
    """не допускает повторно считать старые PDF новой внешней проверкой."""
    reference_hashes = set()
    reference_urls = set()
    for path in reference_paths:
        reference = load_corpus(path)
        reference_hashes.update(source["sha256"] for source in reference["sources"])
        reference_urls.update(source["url"] for source in reference["sources"])
    for source in corpus["sources"]:
        if source["sha256"] in reference_hashes or source["url"] in reference_urls:
            raise ValueError(f"New corpus overlaps reference source: {source['id']}")


def _download_source(url: str) -> bytes:
    request = Request(url, headers={"User-Agent": "DocFlow academic evaluation/1.0"})
    with urlopen(request, timeout=30) as response:
        payload = response.read(MAX_SOURCE_BYTES + 1)
    if len(payload) > MAX_SOURCE_BYTES or not payload.startswith(b"%PDF"):
        raise ValueError("Source is not a PDF within the 20 MiB limit")
    return payload


def _same_visible_pages(first: bytes, second: bytes) -> bool:
    """сравнивает содержимое страниц, игнорируя служебный идентификатор PDF."""
    try:
        with pymupdf.open(stream=first, filetype="pdf") as left:
            with pymupdf.open(stream=second, filetype="pdf") as right:
                if left.page_count != right.page_count:
                    return False
                for number in range(left.page_count):
                    a, b = left[number], right[number]
                    if a.rect != b.rect or a.get_text() != b.get_text():
                        return False
                    image_a, image_b = (
                        a.get_pixmap(alpha=False),
                        b.get_pixmap(alpha=False),
                    )
                    if (image_a.width, image_a.height, image_a.samples) != (
                        image_b.width,
                        image_b.height,
                        image_b.samples,
                    ):
                        return False
                return True
    except (RuntimeError, ValueError):
        return False


def perturb_text(value: str, kind: str, case_id: str) -> str:
    """создаёт контролируемую помеху для проверки устойчивости модели."""
    if kind == "numbers":
        return re.sub(r"\d+", "0", value)
    if kind == "ocr_noise":
        eligible = [index for index, char in enumerate(value) if char in "оаеср"]
        if not eligible:
            return value
        seed = int(digest(case_id.encode("utf-8"))[:16], 16)
        positions = set(
            random.Random(seed).sample(
                eligible, min(len(eligible), max(1, round(len(eligible) * 0.02)))
            )
        )
        return "".join(
            char.translate(OCR_CONFUSABLES) if index in positions else char
            for index, char in enumerate(value)
        )
    raise ValueError(f"Unknown perturbation: {kind}")


def build_case_pdfs(corpus: dict, root: Path, download: bool = False) -> list[dict]:
    """сохраняет проверочные PDF-страницы вне папки проекта."""
    sources_root = root / "sources"
    cases_root = root / "cases"
    sources_root.mkdir(parents=True, exist_ok=True)
    cases_root.mkdir(parents=True, exist_ok=True)
    sources = {source["id"]: source for source in corpus["sources"]}
    case_rows = []

    for case in corpus["cases"]:
        source = sources[case["source"]]
        source_path = sources_root / source["filename"]
        if not source_path.is_file():
            if not download:
                raise FileNotFoundError(f"Missing {source_path}; rerun with --download")
            payload = _download_source(source["url"])
            if digest(payload) != source["sha256"]:
                raise ValueError(f"SHA-256 mismatch for {source['id']}")
            source_path.write_bytes(payload)
        payload = source_path.read_bytes()
        if digest(payload) != source["sha256"]:
            raise ValueError(f"SHA-256 mismatch for {source['id']}")

        with pymupdf.open(stream=payload, filetype="pdf") as original:
            start, end = case["pages"]
            if end > original.page_count:
                raise ValueError(f"Page range exceeds {source['id']} length")
            with pymupdf.open() as selected:
                selected.insert_pdf(original, from_page=start - 1, to_page=end - 1)
                case_payload = selected.tobytes(no_new_id=True)
        case_path = cases_root / f"{case['id']}.pdf"
        if case_path.exists():
            existing = case_path.read_bytes()
            if digest(existing) != digest(case_payload) and not _same_visible_pages(
                existing, case_payload
            ):
                raise ValueError(f"Existing case PDF differs: {case_path}")
            case_payload = existing
        else:
            case_path.write_bytes(case_payload)
        case_rows.append(
            {
                **case,
                "publisher": source["publisher"],
                "url": source["url"],
                "pdf_path": case_path,
                "pdf_sha256": digest(case_payload),
            }
        )
    return case_rows


def evaluate_cases(cases: list[dict]) -> list[dict]:
    """извлекает текст тем же OCR-кодом, что использует AI-сервис."""
    extractor = PdfTextExtractor()
    classifier = DocumentClassifier()
    rows = []
    for case in cases:
        extracted = extractor.extract(case["pdf_path"].read_bytes())
        incomplete = extracted["requires_ocr"] or not extracted["has_text"]
        result = classifier.classify(extracted["text"]) if not incomplete else None
        robustness = {}
        if result:
            for kind in ("numbers", "ocr_noise"):
                altered = classifier.classify(
                    perturb_text(extracted["text"], kind, case["id"])
                )
                robustness[kind] = {
                    "predicted": altered["document_type"],
                    "confidence": round(altered["confidence"], 4)
                    if altered["confidence"] is not None
                    else None,
                    "review_required": altered["review_required"],
                }
        rows.append(
            {
                "case_id": case["id"],
                "source": case["source"],
                "publisher": case["publisher"],
                "url": case["url"],
                "pages": case["pages"],
                "form": case["form"],
                "pdf_sha256": case["pdf_sha256"],
                "text_sha256": digest(extracted["text"].encode("utf-8")),
                "characters": extracted["character_count"],
                "ocr_used": extracted["ocr_used"],
                "expected": case["label"],
                "predicted": result["document_type"] if result else None,
                "confidence": round(result["confidence"], 4)
                if result and result["confidence"] is not None
                else None,
                "review_required": result["review_required"] if result else True,
                "status": "incomplete_text" if incomplete else "ok",
                "robustness": robustness,
            }
        )
    return rows


def summarize(rows: list[dict]) -> dict:
    """считает ошибки и опасное автопринятие без зачёта неполного OCR."""
    valid = [row for row in rows if row["status"] == "ok"]
    known = [row for row in valid if row["expected"] != "OTHER"]
    other = [row for row in valid if row["expected"] == "OTHER"]
    per_class = {}
    for label in KNOWN_LABELS:
        actual = [row for row in known if row["expected"] == label]
        predicted = [row for row in valid if row["predicted"] == label]
        correct = sum(row["predicted"] == label for row in actual)
        precision = correct / len(predicted) if predicted else 0.0
        recall = correct / len(actual) if actual else 0.0
        per_class[label] = {
            "support": len(actual),
            "correct": correct,
            "precision": round(precision, 4),
            "recall": round(recall, 4),
            "f1": round(2 * precision * recall / (precision + recall), 4)
            if precision + recall
            else 0.0,
        }
    publishers = {}
    for publisher in sorted({row["publisher"] for row in valid}):
        subset = [row for row in valid if row["publisher"] == publisher]
        publishers[publisher] = {
            "cases": len(subset),
            "known_correct": sum(
                row["expected"] != "OTHER" and row["expected"] == row["predicted"]
                for row in subset
            ),
            "unsafe_auto_accepted": sum(
                not row["review_required"] and row["expected"] != row["predicted"]
                for row in subset
            ),
        }
    robustness = {}
    for kind in ("numbers", "ocr_noise"):
        available = [row for row in valid if kind in row.get("robustness", {})]
        known_perturbed = [row for row in available if row["expected"] != "OTHER"]
        robustness[kind] = {
            "evaluated": len(available),
            "prediction_changed": sum(
                row["robustness"][kind]["predicted"] != row["predicted"]
                for row in available
            ),
            "known_correct": sum(
                row["robustness"][kind]["predicted"] == row["expected"]
                for row in known_perturbed
            ),
            "known_total": len(known_perturbed),
            "unsafe_auto_accepted": sum(
                not row["robustness"][kind]["review_required"]
                and row["robustness"][kind]["predicted"] != row["expected"]
                for row in available
            ),
        }
    sensitivity = {}
    scored = [row for row in valid if row.get("confidence") is not None]
    for threshold in (0.50, 0.60, 0.70, 0.80):
        accepted = [
            row
            for row in scored
            if row["predicted"] != "OTHER" and row["confidence"] >= threshold
        ]
        sensitivity[f"{threshold:.2f}"] = {
            "evaluated": len(scored),
            "accepted": len(accepted),
            "wrong_accepted": sum(
                row["predicted"] != row["expected"] for row in accepted
            ),
            "other_accepted": sum(row["expected"] == "OTHER" for row in accepted),
        }
    return {
        "total_cases": len(rows),
        "incomplete_text": len(rows) - len(valid),
        "known_total": len(known),
        "known_correct": sum(row["expected"] == row["predicted"] for row in known),
        "known_false_other": sum(row["predicted"] == "OTHER" for row in known),
        "known_auto_accepted": sum(not row["review_required"] for row in known),
        "other_total": len(other),
        "other_detected": sum(row["predicted"] == "OTHER" for row in other),
        "other_accepted": sum(not row["review_required"] for row in other),
        "unsafe_auto_accepted": sum(
            not row["review_required"] and row["expected"] != row["predicted"]
            for row in valid
        ),
        "macro_f1": round(sum(item["f1"] for item in per_class.values()) / 4, 4),
        "per_class": per_class,
        "per_publisher": publishers,
        "robustness": robustness,
        "threshold_sensitivity": sensitivity,
    }


def main() -> None:
    """готовит внешние PDF и сохраняет результат без текста документов."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--corpus", type=Path, default=DEFAULT_CORPUS)
    parser.add_argument("--root", type=Path, default=DEFAULT_ROOT)
    parser.add_argument("--download", action="store_true")
    parser.add_argument("--prepare-only", action="store_true")
    parser.add_argument("--output", type=Path)
    parser.add_argument("--exclude-corpus", type=Path, action="append", default=[])
    args = parser.parse_args()
    corpus = load_corpus(args.corpus)
    reject_reference_overlap(corpus, args.exclude_corpus)
    cases = build_case_pdfs(corpus, args.root, args.download)
    if args.prepare_only:
        print(f"Prepared {len(cases)} case PDFs in {args.root / 'cases'}")
        return
    rows = evaluate_cases(cases)
    result = {"summary": summarize(rows), "cases": rows}
    serialized = json.dumps(result, ensure_ascii=False, indent=2)
    if args.output:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(serialized + "\n", encoding="utf-8")
    print(json.dumps(result, ensure_ascii=True, indent=2))


if __name__ == "__main__":
    main()
