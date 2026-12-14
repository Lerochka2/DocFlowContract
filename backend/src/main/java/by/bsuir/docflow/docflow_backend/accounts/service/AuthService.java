package by.bsuir.docflow.docflow_backend.accounts.service;

import by.bsuir.docflow.docflow_backend.accounts.dto.auth.CurrentUserResponse;
import by.bsuir.docflow.docflow_backend.accounts.dto.auth.LoginRequest;
import by.bsuir.docflow.docflow_backend.accounts.dto.auth.LoginResponse;
import by.bsuir.docflow.docflow_backend.accounts.model.AppUser;
import by.bsuir.docflow.docflow_backend.exception.InvalidCredentialsException;
import by.bsuir.docflow.docflow_backend.accounts.repository.AppUserRepository;
import by.bsuir.docflow.docflow_backend.security.JwtService;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** проверяет учётные данные и возвращает сведения о вошедшем пользователе. */
@Service
public class AuthService {

    private final AppUserRepository userRepository;

    private final PasswordEncoder passwordEncoder;

    private final JwtService jwtService;


    public AuthService(
            AppUserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService
    ) {
        this.userRepository =
                userRepository;

        this.passwordEncoder =
                passwordEncoder;

        this.jwtService =
                jwtService;
    }


    @Transactional(readOnly = true)
    /** проверяет пароль и выдаёт данные сеанса с JWT-токеном. */
    public LoginResponse login(
            LoginRequest request
    ) {

        AppUser user =
                userRepository
                        .findByLogin(
                                request.getLogin()
                        )
                        .orElseThrow(
                                () ->
                                        new InvalidCredentialsException(
                                                "Неверный логин или пароль"
                                        )
                        );

        if (
                !Boolean.TRUE.equals(
                        user.getEnabled()
                )
        ) {

            throw new InvalidCredentialsException(
                    "Неверный логин или пароль"
            );
        }

        if (
                !passwordEncoder.matches(
                        request.getPassword(),
                        user.getPasswordHash()
                )
        ) {

            throw new InvalidCredentialsException(
                    "Неверный логин или пароль"
            );
        }

        String token =
                jwtService.generateToken(
                        user
                );

        return new LoginResponse(
                user.getId(),
                user.getLogin(),
                user.getFullName(),
                user.getEmail(),
                user.getRole().getCode(),
                token
        );
    }


    @Transactional(readOnly = true)
    public CurrentUserResponse getCurrentUser(
            Long userId
    ) {

        AppUser user =
                userRepository
                        .findById(
                                userId
                        )
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.UNAUTHORIZED,
                                                "Пользователь не найден"
                                        )
                        );

        if (
                !Boolean.TRUE.equals(
                        user.getEnabled()
                )
        ) {

            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Учетная запись пользователя отключена"
            );
        }

        return new CurrentUserResponse(
                user.getId(),
                user.getLogin(),
                user.getFullName(),
                user.getEmail(),
                user.getRole().getCode()
        );
    }
}