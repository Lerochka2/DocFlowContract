package by.bsuir.docflow.docflow_backend.accounts.dto.profile;

public record ProfileDetailsResponse(
        String phone, String position, String department,
        String contactEmail, String photoDataUrl
) {}
