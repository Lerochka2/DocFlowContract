# Persistent document batches Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Keep accepted PDF batches processing after browser closure or backend restart, while preserving the existing single-document flow.

**Architecture:** A MySQL-backed queue stores a batch and one item per PDF. A scheduled Java worker atomically leases one item, calls the existing AI service, and records a per-file result; expired leases are reclaimed after restart. The Angular page submits the whole batch and polls the owner's persisted status.

**Tech Stack:** Spring Boot 4, JDBC/MySQL 8.4, Flyway, Angular, RxJS, JUnit, Vitest.

**Spec:** User request of 27 December 2026 for criteria 1, 2, 3, and 6.

## Global Constraints

- Only PDF, at most 10 files and 20 MiB per file.
- Keep the existing single-file API and AI routing behavior.
- A failed file must not stop the others.
- Never automatically change the legal content of a PDF.
- Batch read access belongs to its uploader; writing requires ADMIN or DOCUMENT_OPERATOR.
- Do not claim that a local Compose setup proves deployment on multiple physical nodes.

## Review Focus

- Browser closes immediately after the server accepts a batch: work continues and status is visible after login.
- Backend dies during AI analysis: expired lease is reclaimed; completed analysis is not duplicated.
- AI is temporarily unavailable: bounded retry, then a visible failure and manual retry action.
- One invalid PDF does not suppress accepted files.
- A user cannot inspect another user's batch by guessing its ID.

---

### Task 1: Persisted queue and worker

**Files:** `backend/src/main/resources/db/migration/V24__document_batches.sql`, new classes in `backend/.../documents/batch/`, tests in `backend/src/test/.../documents/batch/`.

**Interfaces:** `DocumentBatchService.create(MultipartFile[], Long)`, `DocumentBatchService.get(Long, Long)`, `DocumentBatchWorker.processNext()`.

- [ ] Write tests for partial success, retry, lease recovery, duplicate analysis prevention, and owner access.
- [ ] Run them and observe failure before implementation.
- [ ] Add migration, atomic claim, bounded retries, and batch endpoints.
- [ ] Run tests and verify persistence across backend restart.

### Task 2: Persistent batch UI

**Files:** `frontend/src/app/core/workspace/workspace.service.ts`, `frontend/src/app/pages/documents/documents.ts`, `.html`, `.scss`, and focused specs.

**Interfaces:** `POST /api/document-batches` and `GET /api/document-batches/{id}` plus list of recent batches.

- [ ] Write a failing test for submission, polling, and re-entry.
- [ ] Replace the in-tab processing path for multiple files with the batch API.
- [ ] Test narrow screen, one-file failure, and network interruption.

### Task 3: Architecture and resilience evidence

**Files:** Compose, health/metrics configuration, relevant tests and documentation.

- [ ] Prove queue recovery with a restarted worker.
- [ ] Add only verified monitoring and scaling configuration; document what still requires extra hosts and TLS infrastructure.
- [ ] Run complete relevant backend, frontend, AI, and Docker checks.
