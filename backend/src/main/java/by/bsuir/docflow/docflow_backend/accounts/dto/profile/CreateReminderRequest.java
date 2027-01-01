package by.bsuir.docflow.docflow_backend.accounts.dto.profile;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/** принимает текст нового личного напоминания. */
public record CreateReminderRequest(

        @NotBlank(
                message = "Введите текст напоминания"
        )
        @Size(
                max = 1000,
                message = "Напоминание не должно превышать 1000 символов"
        )
        String text,
        LocalDate dueDate,
        @Size(max = 255) String assignee

) {
}
