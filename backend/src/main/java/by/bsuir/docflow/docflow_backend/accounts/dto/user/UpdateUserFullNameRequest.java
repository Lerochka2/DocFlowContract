package by.bsuir.docflow.docflow_backend.accounts.dto.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** принимает новое полное имя пользователя. */
public record UpdateUserFullNameRequest(

        @NotBlank(message = "Необходимо указать ФИО")
        @Size(
                max = 255,
                message = "ФИО не должно превышать 255 символов"
        )
        String fullName

) {
}