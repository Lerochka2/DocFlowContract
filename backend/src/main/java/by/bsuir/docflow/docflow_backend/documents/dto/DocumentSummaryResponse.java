package by.bsuir.docflow.docflow_backend.documents.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** передаёт краткие сведения о документе и связанных этапах его обработки. */
public record DocumentSummaryResponse(
        Long documentId,
        Long fileId,
        String originalName,
        String documentType,
        String status,

        String documentNumber,
        LocalDate documentDate,
        BigDecimal amount,
        String currency,
        String subject,
        LocalDate validFrom,
        LocalDate validTo,

        String expirationStatus,
        Long daysUntilExpiration,

        AiSummary ai,
        RoutingSummary routing,
        LinkSummary link,
        SedSummary sed,

        int linkedDocumentsCount
) {

    /** передаёт краткий итог AI-обработки для общей сводки. */
    public record AiSummary(
            Long resultId,
            String predictedType,
            BigDecimal confidence,
            String processingStatus
    ) {
    }

    /** передаёт краткий итог маршрутизации для общей сводки. */
    public record RoutingSummary(
            Long routeId,
            String routingTarget,
            String routingStatus,
            String routingReason,
            LocalDateTime routedAt
    ) {
    }

    /** передаёт краткие сведения о связи с договором для общей сводки. */
    public record LinkSummary(
            Long linkId,
            Long contractDocumentId,
            String contractDocumentNumber,
            LocalDate contractDocumentDate,
            LocalDateTime linkedAt
    ) {
    }

    /** передаёт краткий итог подготовки и отправки в СЭД. */
    public record SedSummary(
            Long dispatchId,
            String dispatchStatus,
            String externalDocumentId,
            String responseMessage,
            LocalDateTime sentAt
    ) {
    }
}