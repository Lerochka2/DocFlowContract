package by.bsuir.docflow.docflow_backend.accounts.dto.auth;

import jakarta.validation.constraints.NotBlank;

/** принимает логин и пароль для входа. */
public class LoginRequest {

    @NotBlank
    private String login;

    @NotBlank
    private String password;

    public LoginRequest() {
    }

    public String getLogin() {
        return login;
    }

    public void setLogin(String login) {
        this.login = login;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }
}