package by.bsuir.docflow.docflow_backend.accounts.dto.profile;

import java.time.LocalDateTime;
import java.time.LocalDate;

/** передаёт личное напоминание пользователя. */
public record UserReminderResponse(
        Long id,
        String text,
        LocalDateTime createdAt,
        LocalDate dueDate,
        String assignee,
        boolean completed
) {
}
