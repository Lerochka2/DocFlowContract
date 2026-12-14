package by.bsuir.docflow.docflow_backend.documents.dto;

import java.time.LocalDateTime;

/** передаёт сведения о договоре, связанном с документом. */
public record DocumentLinkDetailsResponse(
        Long linkId,
        Long childDocumentId,
        String childDocumentType,
        String childDocumentStatus,
        Long contractDocumentId,
        String contractDocumentType,
        String contractDocumentStatus,
        LocalDateTime linkedAt
) {
}