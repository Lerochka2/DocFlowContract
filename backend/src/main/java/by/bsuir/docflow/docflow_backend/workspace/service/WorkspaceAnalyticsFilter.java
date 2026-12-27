package by.bsuir.docflow.docflow_backend.workspace.service;

import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.enums.ContractExpirationStatus;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentStatus;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentType;
import by.bsuir.docflow.docflow_backend.documents.service.ContractExpirationService;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Locale;

/** Применяет одинаковую область документов к сводке и графикам активности. */
final class WorkspaceAnalyticsFilter {
    private WorkspaceAnalyticsFilter() {}

    static List<Document> apply(List<Document> documents, String type, String status,
                                String expirationStatus, ContractExpirationService expirationService) {
        DocumentType documentType = parse(DocumentType.class, type);
        DocumentStatus documentStatus = parse(DocumentStatus.class, status);
        ContractExpirationStatus expiration = parse(ContractExpirationStatus.class, expirationStatus);
        return documents.stream()
                .filter(document -> documentType == null || document.getDocumentType() == documentType)
                .filter(document -> documentStatus == null || document.getStatus() == documentStatus)
                .filter(document -> expiration == null || expirationService.calculate(document).status() == expiration)
                .toList();
    }

    private static <T extends Enum<T>> T parse(Class<T> type, String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Неизвестный фильтр: " + value);
        }
    }
}
