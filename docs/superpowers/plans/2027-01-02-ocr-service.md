# OCR Service Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Extract CPU-heavy scanned-page recognition into an internal service without losing safe retry behavior.

**Architecture:** Add a FastAPI OCR endpoint in a dedicated image; keep the existing local OCR path for standalone runs. In Docker, the AI extractor calls the OCR API for each scanned page and maps temporary transport failures to HTTP 503 for the existing batch retry queue.

**Tech Stack:** Python 3.12, FastAPI, PyMuPDF, Docker Compose, Prometheus, unittest.

**Spec:** `docs/superpowers/specs/2027-01-02-ocr-service-design.md`.

## Task 1 — OCR API

- [x] Add failing tests for token enforcement, PDF validation, size limit, and actual Russian scan recognition.
- [x] Implement `app/ocr_api.py` using existing `ocr_worker.recognize`, bounded execution, and no document logging.
- [x] Add `requirements-ocr.txt` and `Dockerfile.ocr`; run OCR API tests.

## Task 2 — AI client and safe retries

- [x] Add failing tests for remote recognition, timeout/outage, invalid response, and unchanged local mode.
- [x] Add remote client in `app/services/pdf_text_extractor.py` selected by `DOCFLOW_OCR_BASE_URL`.
- [x] Map OCR unavailability to AI HTTP 503 in `run_pdf_task`; verify batch retry expectations.
- [x] Run all Python tests and formatting checks.

## Task 3 — Container and monitoring integration

- [x] Add OCR service to `compose.yaml`, route AI replicas to it, and add Prometheus target and alert with rule tests.
- [x] Build/run isolated Docker stack, test scanned PDF through backend and failure/recovery without changing working data.
- [x] Run Java, frontend, E2E, model, Compose, and Prometheus checks; document evidence and limits.

## Review focus

- [x] OCR API never accepts unauthenticated requests in Docker.
- [x] Invalid PDF and oversized body are rejected before recognition.
- [x] OCR transport failure reaches batch retry as 503, without silent auto-acceptance.
- [x] Native text PDF does not call OCR service.
- [x] Docker service port is internal and no file text enters metrics or logs.
