package by.bsuir.docflow.docflow_backend.accounts.dto.auth;

/** передаёт сведения о текущем пользователе после проверки доступа. */
public class CurrentUserResponse {

    private final Long userId;

    private final String login;

    private final String fullName;

    private final String email;

    private final String role;


    public CurrentUserResponse(
            Long userId,
            String login,
            String fullName,
            String email,
            String role
    ) {
        this.userId =
                userId;

        this.login =
                login;

        this.fullName =
                fullName;

        this.email =
                email;

        this.role =
                role;
    }


    public Long getUserId() {
        return userId;
    }


    public String getLogin() {
        return login;
    }


    public String getFullName() {
        return fullName;
    }


    public String getEmail() {
        return email;
    }


    public String getRole() {
        return role;
    }
}