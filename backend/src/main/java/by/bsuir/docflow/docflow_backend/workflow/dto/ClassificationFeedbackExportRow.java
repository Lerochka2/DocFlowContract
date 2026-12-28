package by.bsuir.docflow.docflow_backend.workflow.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** передаёт администратору только метки проверки, без текста и данных специалиста. */
public record ClassificationFeedbackExportRow(
        Long id,
        Long documentId,
        Long sourceFileId,
        Long aiResultId,
        String predictedType,
        String finalType,
        boolean corrected,
        String modelVersion,
        BigDecimal confidence,
        LocalDateTime reviewedAt
) { }
