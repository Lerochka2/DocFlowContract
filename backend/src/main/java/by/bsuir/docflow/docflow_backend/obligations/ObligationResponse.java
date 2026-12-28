package by.bsuir.docflow.docflow_backend.obligations;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** данные обязательства для карточки документа и контроля сроков. */
public record ObligationResponse(Long id, Long contractDocumentId, Long sourceDocumentId,
        ObligationKind kind, LocalDate dueDate, Integer pageNumber, String excerpt,
        ObligationStatus status, boolean currentFile, Long supersedesId,
        LocalDateTime reviewedAt, LocalDateTime completedAt) { }
