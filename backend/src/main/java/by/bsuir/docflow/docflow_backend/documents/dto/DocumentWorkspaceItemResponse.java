package by.bsuir.docflow.docflow_backend.documents.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** передаёт документ для списка рабочего пространства. */
public record DocumentWorkspaceItemResponse(
        Long documentId,
        Long fileId,
        String originalName,
        String documentType,
        String status,
        String documentNumber,
        LocalDate documentDate,
        String subject,
        BigDecimal amount,
        String currency,

        String expirationStatus,
        Long daysUntilExpiration,

        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        Integer matchPageNumber,
        String matchExcerpt
) {
}
