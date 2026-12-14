package by.bsuir.docflow.docflow_backend.documents.dto;

/** описывает договор, который можно выбрать для привязки документа. */
public record ContractCandidateResponse(
        Long contractDocumentId,
        String documentNumber,
        String documentDate,
        String subject,
        String status
) {
}