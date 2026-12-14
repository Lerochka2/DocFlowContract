package by.bsuir.docflow.docflow_backend.documents.dto;

import java.time.LocalDateTime;

/** передаёт созданную связь документа с договором. */
public record DocumentLinkResponse(
        Long linkId,
        Long childDocumentId,
        String childDocumentType,
        Long contractDocumentId,
        String contractDocumentType,
        String documentStatus,
        String routingTarget,
        String routingStatus,
        LocalDateTime linkedAt
) {
}