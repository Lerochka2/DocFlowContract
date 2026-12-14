package by.bsuir.docflow.docflow_backend.accounts.dto.profile;

import java.time.LocalDateTime;

/** передаёт личное напоминание пользователя. */
public record UserReminderResponse(
        Long id,
        String text,
        LocalDateTime createdAt
) {
}