package by.bsuir.docflow.docflow_backend.workflow.dto;

/** передаёт результат ручной проверки документа. */
public record ManualReviewResponse(
        Long documentId,
        String documentType,
        String documentStatus,
        String routingTarget,
        String routingStatus
) {
}