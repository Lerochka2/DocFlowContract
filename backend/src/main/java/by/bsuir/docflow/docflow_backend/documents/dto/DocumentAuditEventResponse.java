package by.bsuir.docflow.docflow_backend.documents.dto;

import java.time.LocalDateTime;

/** передаёт одно событие из истории документа. */
public record DocumentAuditEventResponse(
        Long id,
        Long documentId,
        String eventType,
        String actorType,
        Long userId,
        String actorName,
        String description,
        String details,
        LocalDateTime createdAt
) {
}