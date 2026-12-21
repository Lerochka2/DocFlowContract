package by.bsuir.docflow.docflow_backend.documents.dto.version;

import java.util.List;

/** показывает результат проверки текущей редакции без изменения карточки документа. */
public record DocumentCorrectionPreviewResponse(
        Long fileId,
        String predictedType,
        Double confidence,
        boolean reviewRequired,
        boolean ocrUsed,
        boolean requiresOcr,
        List<DocumentVersionComparisonResponse.MetadataChange> metadataSuggestions
) {
}
