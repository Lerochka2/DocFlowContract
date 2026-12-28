package by.bsuir.docflow.docflow_backend.documents.dto;

/** сообщает, сколько страниц текущего PDF доступны поиску после переиндексации. */
public record DocumentPageIndexResponse(Long documentId, Long sourceFileId,
                                        int indexedPages, boolean requiresOcr) {
}
