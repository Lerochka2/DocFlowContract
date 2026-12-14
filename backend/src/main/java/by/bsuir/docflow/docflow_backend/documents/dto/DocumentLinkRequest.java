package by.bsuir.docflow.docflow_backend.documents.dto;

/** принимает идентификатор договора для создания связи. */
public record DocumentLinkRequest(
        Long contractDocumentId
) {
}