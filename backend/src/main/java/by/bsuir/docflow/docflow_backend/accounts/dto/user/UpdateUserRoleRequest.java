package by.bsuir.docflow.docflow_backend.accounts.dto.user;

import jakarta.validation.constraints.NotBlank;

/** принимает новую роль пользователя. */
public record UpdateUserRoleRequest(

        @NotBlank(message = "Необходимо указать роль")
        String roleCode

) {
}