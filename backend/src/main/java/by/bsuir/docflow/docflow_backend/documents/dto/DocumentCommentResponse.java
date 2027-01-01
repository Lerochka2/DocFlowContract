package by.bsuir.docflow.docflow_backend.documents.dto;

import java.time.LocalDateTime;

/** передаёт комментарий вместе с автором и временем создания. */
public record DocumentCommentResponse(
        Long id,
        Long documentId,
        Long userId,
        String userFullName,
        String comment,
        LocalDateTime createdAt,
        Long parentCommentId,
        Integer pageNumber
) {
}
