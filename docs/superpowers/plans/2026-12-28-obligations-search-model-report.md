# Contract obligations, PDF search, model review, and report design

> **For agentic workers:** use superpowers:executing-plans and test-driven-development for each task. Mark actual verification, not assumed success.

**Goal:** Add reviewable contract obligations, access-controlled PDF content search, a safe classifier improvement workflow, and a clearer dashboard PDF report without breaking existing flows.

**Architecture:** Persist extracted text by PDF page and file version. Search and obligation extraction read this shared source. Obligation candidates require specialist confirmation before tasks or reminders; amendments propose updates rather than silently replacing legal decisions. Classifier candidates stay offline until a privacy review and independent comparison passes. Dashboard PDF keeps existing data and templates but uses a redesigned layout.

**Tech stack:** Spring Boot, Flyway/MySQL, Angular, Python/scikit-learn, jsPDF, JUnit/Vitest/pytest/Playwright.

**Spec:** User request of 28 December 2026.

## Task 1 — Page text foundation

- [x] Write a failing backend test for page text storage on successful analysis and replacement when the source PDF changes.
- [x] Persist one row per page, tied to document and current source file; do not expose text from older versions in search.
- [x] Verify transaction, empty/OCR-limited text, and existing analysis tests.

## Task 2 — Content search

- [x] Write failing tests for matching page/excerpt, current version, and role-based access.
- [x] Add indexed or bounded page search and return page/excerpt alongside existing workspace results.
- [x] Display the match in the existing search UI; verify long Cyrillic terms, no result, and narrow width.

## Task 3 — Contract obligations

- [x] Write failing extraction tests for payment, delivery, and validity dates with safe negative examples.
- [x] Persist candidates with source page, excerpt, file version, explicit rule-based limitations (without a fabricated confidence), and confirmation state.
- [x] Give authorized specialists confirm/edit/reject controls; create due tasks/reminders only from confirmed entries.
- [x] On linked amendment, propose superseding the affected obligation; preserve original and require confirmation.
- [x] Verify history, access control, idempotency, changed PDF, and due-date behavior.

## Task 4 — Classifier improvement lifecycle

- [x] Write failing tests for privacy sanitization, dataset grouping, per-class comparison, unsafe auto-acceptance, and rollback.
- [x] Export only confirmed corrections through an authorized workflow; require human review of redacted training text.
- [x] Train a candidate independently, compare it with active model on held-out groups, and gate activation on explicit evidence. Keep the active model unchanged without suitable real data.
- [x] Provide versioned candidate metadata and a reversible activation mechanism with audit trail.

## Task 5 — Dashboard PDF

- [x] Write focused test for redesigned report structure and page bounds.
- [x] Improve typography, hierarchy, spacing, graph/table presentation, and footer while preserving Russian data, filters, and templates.
- [x] Render a sample PDF, inspect pages visually, fix clipping, then run existing report and download tests.

## Final verification

- [x] Run related backend, frontend, AI, and browser tests; apply migrations in isolated Docker stack.
- [x] Verify existing single and batch document flows still work, inspect actual PDF, review code, and document limits honestly.

## Operational limits after verification

- The active classifier remains v4. No target-workflow, privacy-reviewed independent set was available to justify training or activating v5.
- Newly analyzed PDFs are indexed automatically. The 31 PDFs already in the working database still need the documented admin reindex operation; the local Docker password did not authenticate to the existing administrator account (HTTP 401), so no access control was bypassed.
- The backend Docker image used for browser and deployment checks was built from the locally packaged, tested Java archive. A standard multi-stage Docker build was attempted but Maven Central timed out while fetching Byte Buddy. The repository Dockerfile remains unchanged.
