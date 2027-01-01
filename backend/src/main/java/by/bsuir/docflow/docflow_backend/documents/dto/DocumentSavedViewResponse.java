package by.bsuir.docflow.docflow_backend.documents.dto;

public record DocumentSavedViewResponse(
        Long id,
        String name,
        String query,
        String type,
        String status,
        String expirationStatus
) { }
