# Document Change Proposals Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task.

**Goal:** Allow DocFlow users to propose, review and export page-linked wording changes for PDF documents.

**Architecture:** Keep uploaded PDF versions immutable. Store proposals against one document version, with page, original excerpt, proposed wording, reason, author, reviewer and decision. Reuse document access checks, existing version history, Angular document details and bundled jsPDF with Cyrillic fonts.

**Tech Stack:** Spring Boot 4, JPA/MySQL/Flyway, Angular, jsPDF.

**Spec:** An authorized user with document access can submit a change to the current version. An administrator, lawyer or contract manager with document access can accept or reject it; only pending proposals are decidable. Proposals remain attached to their original version after another PDF is uploaded. The document page shows all proposals and downloads a readable Russian PDF register of changes. No proposed text silently replaces source PDF or legal decisions.

## Global Constraints

- Document uploads remain PDF-only; existing files and versions are never overwritten.
- Every read and write checks document access; decision additionally checks reviewer role.
- The browser report uses existing bundled jsPDF and DejaVu fonts; no remote dependency.
- Ruling: new uploads currently lack an initial version record, so create it on upload and backfill only documents with no version history; otherwise no new proposal could be attached.

## Review Focus

- A proposal for another document's version must fail.
- A stale version cannot receive a new proposal.
- Empty or oversized excerpts/wording and invalid page must fail.
- Repeated decision must fail without changing history.
- A user without access must not read or write proposals, including PDF export data.

### Task 1: Persist and review proposals

**Files:** Add Flyway V28, entity, repository, DTO, service and controller in `backend/src/main/java/by/bsuir/docflow/docflow_backend/documents/`; modify `security/SecurityConfig.java`; test in `backend/src/test/java/by/bsuir/docflow/docflow_backend/documents/service/DocumentChangeProposalServiceTest.java`.

- [x] Write tests for creation, document/version access, validation, decision transition and audit.
- [x] Run focused tests and confirm they fail before implementation.
- [x] Add persistence, API and role/object access guards.
- [x] Re-run focused tests and backend suite (111 tests passed in isolated MySQL).

### Task 2: Add document-page workflow and export

**Files:** Add Angular change-proposal API and standalone component under `frontend/src/app/pages/document-details/`; add a report generator using bundled jsPDF; modify document details page and security roles exposed to the component; add focused Angular tests.

- [x] Write tests for proposal and decision actions, version binding and PDF register content.
- [x] Run focused tests and confirm red state.
- [x] Implement the component, API and report.
- [x] Run focused tests and frontend build (104 tests passed).

### Task 3: Verify complete path

- [x] Run backend and frontend checks; inspect Flyway migration and git diff.
- [x] Rebuild Docker services and check the migrated backend endpoint and browser page.
- [x] Report results and any test-environment limits honestly (13 browser scenarios passed, 1 skipped).
