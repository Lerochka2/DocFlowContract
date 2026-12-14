package by.bsuir.docflow.docflow_backend.documents.dto;

import java.time.LocalDateTime;

/** передаёт состояние документа после архивирования или восстановления. */
public record DocumentArchiveResponse(
        Long documentId,
        String status,
        LocalDateTime updatedAt
) {
}