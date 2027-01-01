package by.bsuir.docflow.docflow_backend.accounts.dto.profile;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record UpdateReminderRequest(
        @NotNull Boolean completed,
        LocalDate dueDate,
        @Size(max = 255) String assignee
) {}
