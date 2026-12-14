package by.bsuir.docflow.docflow_backend.accounts.dto.user;

import jakarta.validation.constraints.NotNull;

/** принимает новое состояние доступа пользователя. */
public record UpdateUserEnabledRequest(

        @NotNull(message = "Необходимо указать состояние пользователя")
        Boolean enabled

) {
}