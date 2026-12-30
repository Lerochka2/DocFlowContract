package by.bsuir.docflow.docflow_backend.documents.dto;

import java.time.LocalDateTime;

/** передаёт правку вместе с автором, редакцией и решением. */
public record DocumentChangeProposalResponse(
        Long id, Long documentId, Long versionId, Integer versionNumber, Integer pageNumber,
        String originalText, String proposedText, String reason, String status,
        Long authorUserId, String authorFullName, LocalDateTime createdAt,
        Long reviewerUserId, String reviewerFullName, String reviewComment, LocalDateTime reviewedAt) { }
