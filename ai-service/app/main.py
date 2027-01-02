import asyncio
import hmac
import os
import time
from concurrent.futures import ThreadPoolExecutor
from threading import BoundedSemaphore

from fastapi import FastAPI, File, Header, HTTPException, Request, UploadFile
from pydantic import BaseModel, Field
from prometheus_client import Counter, Histogram, make_asgi_app

from app.services.contract_risk_analyzer import ContractRiskAnalyzer
from app.services.document_classifier import DocumentClassifier
from app.services.pdf_text_extractor import PdfTextExtractor
from app.services.text_quality import detect_text_quality_anomalies


MAX_FILE_SIZE = 20 * 1024 * 1024
CONFIDENCE_THRESHOLD = 0.80


def verify_internal_token(provided: str | None) -> None:
    """допускает внутренние запросы только с общим секретом, если он настроен."""
    expected = os.environ.get("DOCFLOW_AI_INTERNAL_TOKEN", "")
    if expected and not hmac.compare_digest(provided or "", expected):
        raise HTTPException(status_code=403, detail="Недоступный внутренний запрос")

# обрабатываем PDF в одном потоке, чтобы OCR не блокировал ответы API.

PDF_EXECUTOR = ThreadPoolExecutor(max_workers=1, thread_name_prefix="pdf-processing")
PDF_SLOT = BoundedSemaphore(1)


async def run_pdf_task(function, *args):
    """выполняет тяжёлую обработку PDF отдельно от HTTP-цикла и ограничивает параллелизм."""
    if not PDF_SLOT.acquire(blocking=False):
        raise HTTPException(status_code=503, detail="Обрабатывается другой PDF. Повторите запрос позже.")
    try:
        future = asyncio.get_running_loop().run_in_executor(PDF_EXECUTOR, function, *args)
    except BaseException:
        PDF_SLOT.release()
        raise
    future.add_done_callback(lambda _: PDF_SLOT.release())
    # при отключении клиента место остаётся занятым до завершения OCR.
    return await asyncio.shield(future)

pdf_text_extractor = PdfTextExtractor()
document_classifier = DocumentClassifier()
contract_risk_analyzer = ContractRiskAnalyzer()


class ClassificationRequest(BaseModel):
    """принимает распознанный текст для определения типа документа."""
    text: str = Field(
        min_length=1,
        description="Распознанный текст документа",
    )


class RiskAnalysisRequest(BaseModel):
    """принимает текст договора для поиска рисков."""
    text: str = Field(
        min_length=1,
        description="Распознанный текст договора",
    )
    page_texts: list[str] | None = Field(default=None, alias="pageTexts")


app = FastAPI(
    title="DocFlow Contract AI Service",
    description=(
        "AI microservice for contract document "
        "processing and classification"
    ),
    version="0.6.0",
)

AI_REQUESTS = Counter(
    "docflow_ai_requests_total", "AI API requests by route and HTTP status",
    ["endpoint", "status"],
)
AI_REQUEST_SECONDS = Histogram(
    "docflow_ai_request_seconds", "AI API request duration in seconds",
    ["endpoint"], buckets=(0.01, 0.05, 0.1, 0.5, 1, 5, 30, 60, 90),
)
METRIC_ENDPOINTS = frozenset({
    "/health", "/extract-text", "/classify-text",
    "/analyze-risks-text", "/analyze", "/internal/analyze",
})


@app.middleware("http")
async def record_request_metrics(request: Request, call_next):
    """считает запросы и время по фиксированным маршрутам без текста документов."""
    if request.url.path.startswith("/metrics"):
        return await call_next(request)
    endpoint = request.url.path if request.url.path in METRIC_ENDPOINTS else "other"
    started = time.perf_counter()
    status = 500
    try:
        response = await call_next(request)
        status = response.status_code
        return response
    finally:
        AI_REQUESTS.labels(endpoint=endpoint, status=str(status)).inc()
        AI_REQUEST_SECONDS.labels(endpoint=endpoint).observe(time.perf_counter() - started)


app.mount("/metrics", make_asgi_app())


@app.get("/health")
def health() -> dict[str, str]:
    """сообщает, что AI-сервис доступен."""
    return {
        "status": "OK",
        "service": "DocFlow Contract AI Service",
    }


@app.post("/extract-text")
async def extract_text(
    file: UploadFile = File(...)
) -> dict:
    """принимает PDF и возвращает извлечённый, при необходимости распознанный текст."""
    file_bytes = await read_and_validate_pdf(file)

    try:
        result = await run_pdf_task(pdf_text_extractor.extract, file_bytes)
    except ValueError as exception:
        raise HTTPException(
            status_code=400,
            detail=str(exception),
        ) from exception

    return {
        "filename": file.filename,
        "pageCount": result["page_count"],
        "characterCount": result["character_count"],
        "hasText": result["has_text"],
        "requiresOcr": result["requires_ocr"],
        "ocrUsed": result["ocr_used"],
        "text": result["text"],
        "pageTexts": result["page_texts"],
    }


@app.post("/classify-text")
def classify_text(
    request: ClassificationRequest
) -> dict:
    """определяет тип документа по переданному тексту."""
    try:
        result = document_classifier.classify(
            request.text
        )
    except ValueError as exception:
        raise HTTPException(
            status_code=400,
            detail=str(exception),
        ) from exception

    return format_classification_result(result)


@app.post("/analyze-risks-text")
def analyze_risks_text(
    request: RiskAnalysisRequest,
    x_docflow_token: str | None = Header(default=None, alias="X-DocFlow-Token"),
) -> dict:
    """проверяет текст договора на рискованные условия."""
    verify_internal_token(x_docflow_token)
    try:
        result = contract_risk_analyzer.analyze(
            request.text,
            page_texts=request.page_texts,
        )
    except ValueError as exception:
        raise HTTPException(
            status_code=400,
            detail=str(exception),
        ) from exception

    return {
        "riskLevel": result["risk_level"],
        "riskScore": result["risk_score"],
        "riskCount": result["risk_count"],
        "risks": result["risks"],
        "summary": result["summary"],
        "analyzerVersion": result["analyzer_version"],
    }


@app.post("/analyze")
async def analyze_document(
    file: UploadFile = File(...)
) -> dict:
    """принимает PDF и запускает извлечение текста вместе с классификацией."""
    file_bytes = await read_and_validate_pdf(file)

    filename = (
        file.filename
        if file.filename
        else "document.pdf"
    )

    return await run_pdf_task(
        analyze_pdf_content,
        filename,
        file_bytes,
    )


@app.post("/internal/analyze")
async def internal_analyze_document(
    request: Request,
    x_docflow_token: str | None = Header(default=None, alias="X-DocFlow-Token"),
    x_filename: str | None = Header(
        default=None,
        alias="X-Filename",
    ),
) -> dict:
    """принимает PDF от основного сервера в теле внутреннего запроса."""
    verify_internal_token(x_docflow_token)
    content_type = request.headers.get(
        "content-type",
        "",
    ).lower()

    if not content_type.startswith(
        "application/pdf"
    ):
        raise HTTPException(
            status_code=400,
            detail="Ожидается Content-Type application/pdf",
        )

    file_bytes = bytearray()
    async for chunk in request.stream():
        if len(file_bytes) + len(chunk) > MAX_FILE_SIZE:
            raise HTTPException(status_code=400, detail="Размер файла превышает 20 МБ")
        file_bytes.extend(chunk)
    file_bytes = bytes(file_bytes)

    validate_pdf_bytes(file_bytes)

    filename = (
        x_filename.strip()
        if x_filename and x_filename.strip()
        else "document.pdf"
    )

    return await run_pdf_task(
        analyze_pdf_content,
        filename,
        file_bytes,
    )


def analyze_pdf_content(
    filename: str,
    file_bytes: bytes,
) -> dict:
    """последовательно извлекает текст и классифицирует документ, если текста достаточно."""
    try:
        extraction_result = pdf_text_extractor.extract(
            file_bytes
        )
    except ValueError as exception:
        raise HTTPException(
            status_code=400,
            detail=str(exception),
        ) from exception

    if not extraction_result["has_text"]:
        return {
            "filename": filename,
            "pageCount": extraction_result["page_count"],
            "characterCount": 0,
            "hasText": False,
            "requiresOcr": True,
            "ocrUsed": extraction_result["ocr_used"],
            "classificationAvailable": False,
            "predictedType": None,
            "documentType": None,
            "confidence": None,
            "classificationAccepted": False,
            "reviewRequired": True,
            "modelVersion": None,
            "probabilities": None,
            "explanation": None,
            "text": "",
            "pageTexts": extraction_result["page_texts"],
        }

    try:
        classification_result = (
            document_classifier.classify(
                extraction_result["text"]
            )
        )
    except ValueError as exception:
        raise HTTPException(
            status_code=400,
            detail=str(exception),
        ) from exception

    formatted = format_classification_result(
        classification_result
    )

    quality_warnings = (detect_text_quality_anomalies(extraction_result["text"])
                        if extraction_result["ocr_used"] else [])
    if quality_warnings:
        # эвристика лишь снимает автопринятие; исходный текст и прогноз остаются доступны.
        formatted["classificationAccepted"] = False
        formatted["documentType"] = None
        formatted["reviewRequired"] = True
        formatted["explanation"] = {
            **(formatted["explanation"] or {}),
            "quality_warnings": quality_warnings,
        }

    if extraction_result["requires_ocr"]:
        # не принимаем тип автоматически, если часть PDF осталась нераспознанной.
        formatted["classificationAccepted"] = False
        formatted["documentType"] = None
        formatted["reviewRequired"] = True

    return {
        "filename": filename,
        "pageCount": extraction_result["page_count"],
        "characterCount":
            extraction_result["character_count"],
        "hasText": True,
        "requiresOcr": extraction_result["requires_ocr"],
        "ocrUsed": extraction_result["ocr_used"],
        "classificationAvailable": True,
        "predictedType":
            formatted["predictedType"],
        "documentType":
            formatted["documentType"],
        "confidence":
            formatted["confidence"],
        "classificationAccepted":
            formatted["classificationAccepted"],
        "reviewRequired":
            formatted["reviewRequired"],
        "modelVersion":
            formatted["modelVersion"],
        "probabilities":
            formatted["probabilities"],
        "explanation":
            formatted["explanation"],
        "text":
            extraction_result["text"],
        "pageTexts": extraction_result["page_texts"],
    }


async def read_and_validate_pdf(
    file: UploadFile
) -> bytes:
    """проверяет имя, формат и содержимое загруженного PDF."""
    if file.filename is None or not file.filename.strip():
        raise HTTPException(
            status_code=400,
            detail="Имя файла отсутствует",
        )

    if not file.filename.lower().endswith(".pdf"):
        raise HTTPException(
            status_code=400,
            detail=(
                "На данном этапе поддерживаются "
                "только PDF-файлы"
            ),
        )

    if file.content_type != "application/pdf":
        raise HTTPException(
            status_code=400,
            detail="Недопустимый MIME-тип файла",
        )

    # ограничиваем память до проверки размера, даже если клиент прислал большой файл.
    file_bytes = await file.read(MAX_FILE_SIZE + 1)

    validate_pdf_bytes(file_bytes)

    return file_bytes


def validate_pdf_bytes(
    file_bytes: bytes
) -> None:
    """отклоняет пустой, слишком большой или неподходящий файл."""
    if not file_bytes:
        raise HTTPException(
            status_code=400,
            detail="Файл пуст",
        )

    if len(file_bytes) > MAX_FILE_SIZE:
        raise HTTPException(
            status_code=400,
            detail="Размер файла превышает 20 МБ",
        )

    if not file_bytes.startswith(b"%PDF-"):
        raise HTTPException(
            status_code=400,
            detail="Содержимое файла не является PDF",
        )


def format_classification_result(
    result: dict
) -> dict:
    """преобразует прогноз модели в ответ API и решает, нужна ли проверка вручную."""
    predicted_type = result["document_type"]

    raw_confidence = result["confidence"]
    confidence = round(raw_confidence, 4) if raw_confidence is not None else None

    accepted = (
        predicted_type != "OTHER" and raw_confidence is not None
        and raw_confidence >= CONFIDENCE_THRESHOLD
    )

    return {
        "predictedType":
            predicted_type,
        "documentType":
            predicted_type
            if accepted
            else None,
        "confidence":
            confidence,
        "classificationAccepted":
            accepted,
        "reviewRequired":
            not accepted,
        "modelVersion":
            result["model_version"],
        "probabilities": {
            label: round(
                probability,
                4,
            )
            for label, probability
            in result["probabilities"].items()
        },
        "explanation": result["explanation"],
    }
