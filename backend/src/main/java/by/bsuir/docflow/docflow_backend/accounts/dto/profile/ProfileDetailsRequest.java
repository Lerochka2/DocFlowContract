package by.bsuir.docflow.docflow_backend.accounts.dto.profile;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;

public record ProfileDetailsRequest(
        @Size(max = 40) String phone,
        @Size(max = 255) String position,
        @Size(max = 255) String department,
        @Email @Size(max = 255) String contactEmail,
        String photoDataUrl
) {}
