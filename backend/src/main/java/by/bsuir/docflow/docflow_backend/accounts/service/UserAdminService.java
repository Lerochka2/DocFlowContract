package by.bsuir.docflow.docflow_backend.accounts.service;

import by.bsuir.docflow.docflow_backend.accounts.dto.user.CreateUserRequest;
import by.bsuir.docflow.docflow_backend.accounts.dto.user.UpdateUserEmailRequest;
import by.bsuir.docflow.docflow_backend.accounts.dto.user.UpdateUserEnabledRequest;
import by.bsuir.docflow.docflow_backend.accounts.dto.user.UpdateUserFullNameRequest;
import by.bsuir.docflow.docflow_backend.accounts.dto.user.UpdateUserRoleRequest;
import by.bsuir.docflow.docflow_backend.accounts.dto.user.UserResponse;
import by.bsuir.docflow.docflow_backend.accounts.model.AppUser;
import by.bsuir.docflow.docflow_backend.accounts.model.Role;
import by.bsuir.docflow.docflow_backend.accounts.repository.AppUserRepository;
import by.bsuir.docflow.docflow_backend.accounts.repository.RoleRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** создаёт пользователей и меняет их данные, роли и статус доступа. */
@Service
public class UserAdminService {

    private static final Set<String> ALLOWED_ROLES =
            Set.of(
                    "ADMIN",
                    "DOCUMENT_OPERATOR",
                    "LAWYER",
                    "CONTRACT_MANAGER"
            );

    private final AppUserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;

    public UserAdminService(
            AppUserRepository userRepository,
            RoleRepository roleRepository,
            PasswordEncoder passwordEncoder
    ) {
        this.userRepository =
                userRepository;

        this.roleRepository =
                roleRepository;

        this.passwordEncoder =
                passwordEncoder;
    }

    @Transactional(readOnly = true)
    public List<UserResponse> getUsers() {

        return userRepository
                .findAll()
                .stream()
                .sorted(
                        Comparator.comparing(
                                AppUser::getId
                        )
                )
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    /** создаёт пользователя после проверки логина, роли и данных формы. */
    public UserResponse createUser(
            CreateUserRequest request
    ) {

        String login =
                normalizeLogin(
                        request.login()
                );

        String fullName =
                normalizeRequiredText(
                        request.fullName(),
                        "Необходимо указать ФИО"
                );

        String email =
                normalizeEmail(
                        request.email()
                );

        if (
                userRepository.existsByLogin(
                        login
                )
        ) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Пользователь с логином "
                            + login
                            + " уже существует"
            );
        }

        if (
                userRepository.existsByEmailIgnoreCase(
                        email
                )
        ) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Пользователь с email "
                            + email
                            + " уже существует"
            );
        }

        Role role =
                getAllowedRole(
                        request.roleCode()
                );

        AppUser user =
                new AppUser();

        user.setLogin(
                login
        );

        user.setFullName(
                fullName
        );

        user.setEmail(
                email
        );

        user.setPasswordHash(
                passwordEncoder.encode(
                        request.password()
                )
        );

        user.setRole(
                role
        );

        user.setEnabled(
                true
        );

        AppUser saved =
                userRepository.save(
                        user
                );

        return toResponse(
                saved
        );
    }

    @Transactional
    public UserResponse updateFullName(
            Long userId,
            UpdateUserFullNameRequest request
    ) {

        AppUser user =
                getUser(
                        userId
                );

        String fullName =
                normalizeRequiredText(
                        request.fullName(),
                        "Необходимо указать ФИО"
                );


        user.setFullName(
                fullName
        );

        return toResponse(
                userRepository.save(
                        user
                )
        );
    }

    @Transactional
    public UserResponse updateEmail(
            Long userId,
            UpdateUserEmailRequest request
    ) {

        AppUser user =
                getUser(
                        userId
                );

        String email =
                normalizeEmail(
                        request.email()
                );

        if (
                userRepository
                        .existsByEmailIgnoreCaseAndIdNot(
                                email,
                                userId
                        )
        ) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Пользователь с email "
                            + email
                            + " уже существует"
            );
        }

        user.setEmail(
                email
        );

        return toResponse(
                userRepository.save(
                        user
                )
        );
    }


    @Transactional
    public UserResponse updateRole(
            Long userId,
            Long currentAdminId,
            UpdateUserRoleRequest request
    ) {

        AppUser user =
                getUser(
                        userId
                );

        Role newRole =
                getAllowedRole(
                        request.roleCode()
                );

        if (
                userId.equals(
                        currentAdminId
                )
                &&
                !"ADMIN".equals(
                        newRole.getCode()
                )
        ) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Нельзя изменить собственную роль администратора"
            );
        }

        user.setRole(
                newRole
        );

        return toResponse(
                userRepository.save(
                        user
                )
        );
    }

    @Transactional
    public UserResponse updateEnabled(
            Long userId,
            Long currentAdminId,
            UpdateUserEnabledRequest request
    ) {

        AppUser user =
                getUser(
                        userId
                );

        if (
                userId.equals(
                        currentAdminId
                )
                &&
                Boolean.FALSE.equals(
                        request.enabled()
                )
        ) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Нельзя заблокировать собственную учетную запись"
            );
        }

        user.setEnabled(
                request.enabled()
        );

        return toResponse(
                userRepository.save(
                        user
                )
        );
    }

    private AppUser getUser(
            Long userId
    ) {

        return userRepository
                .findById(
                        userId
                )
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND,
                                        "Пользователь с ID "
                                                + userId
                                                + " не найден"
                                )
                );
    }

    private Role getAllowedRole(
            String roleCode
    ) {

        if (
                roleCode == null
                        ||
                        roleCode.isBlank()
        ) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Необходимо указать роль"
            );
        }

        String normalized =
                roleCode
                        .trim()
                        .toUpperCase(
                                Locale.ROOT
                        );

        if (
                !ALLOWED_ROLES.contains(
                        normalized
                )
        ) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Недопустимая роль: "
                            + roleCode
            );
        }

        return roleRepository
                .findByCode(
                        normalized
                )
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.BAD_REQUEST,
                                        "Роль "
                                                + normalized
                                                + " отсутствует в системе"
                                )
                );
    }

    private String normalizeLogin(
            String login
    ) {

        if (
                login == null
                        ||
                        login.isBlank()
        ) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Необходимо указать логин"
            );
        }

        String normalized =
                login
                        .trim()
                        .toLowerCase(
                                Locale.ROOT
                        );

        if (
                !normalized.matches(
                        "[a-z0-9._-]{3,100}"
                )
        ) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Логин может содержать только латинские буквы, цифры, точку, дефис и нижнее подчеркивание"
            );
        }

        return normalized;
    }

    private String normalizeEmail(
            String email
    ) {

        String normalized =
                normalizeRequiredText(
                        email,
                        "Необходимо указать email"
                )
                        .toLowerCase(
                                Locale.ROOT
                        );

        if (
                !normalized.matches(
                        "^[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}$"
                                .toLowerCase(
                                        Locale.ROOT
                                )
                )
        ) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Некорректный формат email"
            );
        }

        return normalized;
    }


    private String normalizeRequiredText(
            String value,
            String errorMessage
    ) {

        if (
                value == null
                        ||
                        value.isBlank()
        ) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    errorMessage
            );
        }

        return value.trim();
    }

    private UserResponse toResponse(
            AppUser user
    ) {

        Role role =
                user.getRole();

        return new UserResponse(
                user.getId(),
                user.getLogin(),
                user.getFullName(),
                user.getEmail(),
                role == null
                        ? null
                        : role.getCode(),
                role == null
                        ? null
                        : role.getName(),
                Boolean.TRUE.equals(
                        user.getEnabled()
                ),
                user.getCreatedAt(),
                user.getUpdatedAt(),
                user.getLastLoginAt()
        );
    }
}