package by.bsuir.docflow.docflow_backend.accounts.web;

import by.bsuir.docflow.docflow_backend.accounts.dto.auth.CurrentUserResponse;
import by.bsuir.docflow.docflow_backend.accounts.dto.profile.CreateReminderRequest;
import by.bsuir.docflow.docflow_backend.accounts.dto.profile.UserReminderResponse;
import by.bsuir.docflow.docflow_backend.accounts.dto.profile.UpdateReminderRequest;
import by.bsuir.docflow.docflow_backend.accounts.dto.profile.ProfileDetailsRequest;
import by.bsuir.docflow.docflow_backend.accounts.dto.profile.ProfileDetailsResponse;
import by.bsuir.docflow.docflow_backend.accounts.dto.user.UpdateUserFullNameRequest;
import by.bsuir.docflow.docflow_backend.accounts.service.ProfileService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.MethodArgumentNotValidException;

import java.util.List;
import java.util.Map;

/** обновляет имя пользователя и управляет его напоминаниями. */
@RestController
@RequestMapping("/api/profile")
public class ProfileController {

    private final ProfileService profileService;


    public ProfileController(
            ProfileService profileService
    ) {
        this.profileService =
                profileService;
    }

    @GetMapping("/details")
    public ProfileDetailsResponse getDetails(@AuthenticationPrincipal Jwt jwt) {
        return profileService.getDetails(getUserId(jwt));
    }

    @PutMapping("/details")
    public ProfileDetailsResponse updateDetails(@AuthenticationPrincipal Jwt jwt,
                                                @Valid @RequestBody ProfileDetailsRequest request) {
        return profileService.updateDetails(getUserId(jwt), request);
    }


    @PatchMapping("/full-name")
    public CurrentUserResponse updateFullName(
            @AuthenticationPrincipal
            Jwt jwt,

            @Valid
            @RequestBody
            UpdateUserFullNameRequest request
    ) {

        return profileService
                .updateFullName(
                        getUserId(jwt),
                        request
                );
    }


    @GetMapping("/reminders")
    public List<UserReminderResponse> getReminders(
            @AuthenticationPrincipal
            Jwt jwt
    ) {

        return profileService
                .getReminders(
                        getUserId(jwt)
                );
    }


    @PostMapping("/reminders")
    @ResponseStatus(HttpStatus.CREATED)
    public UserReminderResponse createReminder(
            @AuthenticationPrincipal
            Jwt jwt,

            @Valid
            @RequestBody
            CreateReminderRequest request
    ) {

        return profileService
                .createReminder(
                        getUserId(jwt),
                        request
                );
    }


    @DeleteMapping("/reminders/{reminderId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteReminder(
            @AuthenticationPrincipal
            Jwt jwt,

            @PathVariable
            Long reminderId
    ) {

        profileService
                .deleteReminder(
                        getUserId(jwt),
                        reminderId
                );
    }

    @PatchMapping("/reminders/{reminderId}")
    public UserReminderResponse updateReminder(@AuthenticationPrincipal Jwt jwt,
                                               @PathVariable Long reminderId,
                                               @Valid @RequestBody UpdateReminderRequest request) {
        return profileService.updateReminder(getUserId(jwt), reminderId, request);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, String>> invalidProfileRequest(MethodArgumentNotValidException exception) {
        String message = exception.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getDefaultMessage())
                .filter(value -> value != null && !value.isBlank())
                .findFirst().orElse("Проверьте данные профиля");
        return ResponseEntity.badRequest().body(Map.of("message", message));
    }


    private Long getUserId(
            Jwt jwt
    ) {

        Number userId =
                jwt.getClaim(
                        "userId"
                );

        if (userId == null) {

            throw new IllegalStateException(
                    "JWT не содержит идентификатор пользователя"
            );
        }

        return userId.longValue();
    }
}
