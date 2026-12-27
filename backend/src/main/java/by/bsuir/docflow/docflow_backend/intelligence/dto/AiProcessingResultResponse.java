package by.bsuir.docflow.docflow_backend.intelligence.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** передаёт сохранённый результат AI-обработки документа. */
public record AiProcessingResultResponse(
        Long resultId,
        Long documentId,
        Long sourceFileId,
        String predictedType,
        BigDecimal confidence,
        boolean classificationAccepted,
        boolean reviewRequired,
        boolean ocrUsed,
        String modelVersion,
        String processingStatus,
        String probabilities,
        String explanation,
        String recognizedText,
        LocalDateTime processedAt,
        LocalDateTime createdAt
) {
}
