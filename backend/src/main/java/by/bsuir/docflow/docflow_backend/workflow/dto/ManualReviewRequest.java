package by.bsuir.docflow.docflow_backend.workflow.dto;

import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentType;

/** принимает результат ручной проверки и исправленный тип документа. */
public record ManualReviewRequest(
        DocumentType documentType
) {
}