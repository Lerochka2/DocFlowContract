package by.bsuir.docflow.docflow_backend.workflow.dto;

import java.time.LocalDateTime;

/** передаёт принятое решение по документу. */
public record DocumentDecisionResponse(
        Long id,
        Long documentId,
        String decision,
        String documentStatus,
        String comment,
        Long userId,
        String userFullName,
        LocalDateTime createdAt
) {
}