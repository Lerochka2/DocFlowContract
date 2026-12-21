package by.bsuir.docflow.docflow_backend.documents.dto.version;

import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentType;

/** фиксирует выбранный тип и подтверждение реквизитов именно текущего PDF. */
public record CorrectionResubmitRequest(
        Long fileId,
        DocumentType documentType,
        boolean metadataReviewed
) {
}
