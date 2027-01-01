package by.bsuir.docflow.docflow_backend.documents.dto;

public record DocumentSavedViewRequest(
        String name,
        String query,
        String type,
        String status,
        String expirationStatus
) { }
