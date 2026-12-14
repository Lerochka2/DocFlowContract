package by.bsuir.docflow.docflow_backend.accounts.dto.user;

import java.time.LocalDateTime;

/** передаёт сведения о пользователе для администрирования. */
public record UserResponse(

        Long userId,

        String login,

        String fullName,

        String email,

        String roleCode,

        String roleName,

        boolean enabled,

        LocalDateTime createdAt,

        LocalDateTime updatedAt,

        LocalDateTime lastLoginAt

) {
}