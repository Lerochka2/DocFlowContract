"""изолированный внутренний API распознавания одной PDF-страницы."""

import asyncio
import hmac
import os
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import subprocess
import sys
from threading import BoundedSemaphore

import pymupdf
from fastapi import FastAPI, Header, HTTPException, Request
from prometheus_client import Counter, Gauge, make_asgi_app


MAX_PAGE_BYTES = 20 * 1024 * 1024
PAGE_TIMEOUT_SECONDS = 20
TESSDATA = Path(__file__).resolve().parents[1] / "models" / "tessdata"
OCR_EXECUTOR = ThreadPoolExecutor(max_workers=1, thread_name_prefix="ocr-page")
OCR_SLOT = BoundedSemaphore(1)

app = FastAPI(title="DocFlow OCR Service", version="1.0.0")
app.mount("/metrics", make_asgi_app())
OCR_WORKER_FAILURES = Counter(
    "docflow_ocr_worker_failures_total",
    "OCR subprocess failures without document content",
)
OCR_MODELS_READY = Gauge(
    "docflow_ocr_models_ready", "Availability of both OCR language models"
)
OCR_WORKER_READY = Gauge(
    "docflow_ocr_worker_ready", "Whether the last OCR subprocess completed successfully"
)
OCR_WORKER_READY.set(1)


def _models_ready() -> bool:
    """проверяет наличие обеих языковых моделей распознавания."""
    return all(
        (TESSDATA / f"{language}.traineddata").is_file() for language in ("rus", "eng")
    )


OCR_MODELS_READY.set_function(lambda: 1 if _models_ready() else 0)


def _recognize(page_pdf: bytes) -> str:
    """запускает OCR в отдельном процессе с лимитом времени и памяти страницы."""
    process = subprocess.run(
        [
            sys.executable,
            "-B",
            str(Path(__file__).parent / "services" / "ocr_worker.py"),
            ".",
        ],
        cwd=TESSDATA.resolve(),
        input=page_pdf,
        capture_output=True,
        timeout=PAGE_TIMEOUT_SECONDS,
        check=True,
        creationflags=subprocess.CREATE_NO_WINDOW if os.name == "nt" else 0,
    )
    return process.stdout.decode("utf-8").strip()


@app.get("/health")
def health() -> dict[str, str]:
    """сообщает о готовности OCR и его языковых моделей."""
    if not _models_ready():
        raise HTTPException(status_code=503, detail="OCR-модели недоступны")
    return {"status": "OK", "service": "DocFlow OCR Service"}


@app.post("/internal/ocr-page")
async def recognize_page(
    request: Request,
    x_docflow_token: str | None = Header(default=None, alias="X-DocFlow-Token"),
) -> dict[str, str]:
    """распознаёт только одну страницу после проверки токена, типа и размера."""
    expected = os.getenv("DOCFLOW_AI_INTERNAL_TOKEN", "")
    if not expected:
        raise HTTPException(status_code=503, detail="OCR-сервис не настроен")
    if not hmac.compare_digest(x_docflow_token or "", expected):
        raise HTTPException(status_code=403, detail="Недоступный внутренний запрос")
    if (
        request.headers.get("content-type", "").split(";", 1)[0].strip().lower()
        != "application/pdf"
    ):
        raise HTTPException(status_code=415, detail="Ожидается PDF-страница")
    payload = bytearray()
    async for chunk in request.stream():
        payload.extend(chunk)
        if len(payload) > MAX_PAGE_BYTES:
            raise HTTPException(status_code=413, detail="PDF-страница слишком большая")
    if not payload.startswith(b"%PDF-"):
        raise HTTPException(status_code=400, detail="Некорректная PDF-страница")
    try:
        with pymupdf.open(stream=payload, filetype="pdf") as document:
            if document.needs_pass or document.page_count != 1:
                raise ValueError("Expected one readable page")
    except Exception as exception:
        raise HTTPException(
            status_code=400, detail="Некорректная PDF-страница"
        ) from exception
    if not _models_ready():
        raise HTTPException(status_code=503, detail="OCR-модели недоступны")
    if not OCR_SLOT.acquire(blocking=False):
        raise HTTPException(status_code=503, detail="OCR-сервис занят")
    try:
        future = asyncio.get_running_loop().run_in_executor(
            OCR_EXECUTOR, _recognize, bytes(payload)
        )
    except BaseException:
        OCR_SLOT.release()
        raise
    future.add_done_callback(lambda _: OCR_SLOT.release())
    try:
        text = await asyncio.wait_for(
            asyncio.shield(future), timeout=PAGE_TIMEOUT_SECONDS + 1
        )
    except (
        asyncio.TimeoutError,
        OSError,
        subprocess.SubprocessError,
        UnicodeError,
    ) as exception:
        OCR_WORKER_READY.set(0)
        OCR_WORKER_FAILURES.inc()
        raise HTTPException(
            status_code=503, detail="OCR временно недоступен"
        ) from exception
    OCR_WORKER_READY.set(1)
    return {"text": text}
