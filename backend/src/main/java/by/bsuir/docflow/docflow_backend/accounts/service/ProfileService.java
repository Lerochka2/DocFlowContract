package by.bsuir.docflow.docflow_backend.accounts.service;

import by.bsuir.docflow.docflow_backend.accounts.dto.auth.CurrentUserResponse;
import by.bsuir.docflow.docflow_backend.accounts.dto.profile.CreateReminderRequest;
import by.bsuir.docflow.docflow_backend.accounts.dto.profile.UserReminderResponse;
import by.bsuir.docflow.docflow_backend.accounts.dto.profile.UpdateReminderRequest;
import by.bsuir.docflow.docflow_backend.accounts.dto.profile.ProfileDetailsRequest;
import by.bsuir.docflow.docflow_backend.accounts.dto.profile.ProfileDetailsResponse;
import by.bsuir.docflow.docflow_backend.accounts.dto.user.UpdateUserFullNameRequest;
import by.bsuir.docflow.docflow_backend.accounts.model.AppUser;
import by.bsuir.docflow.docflow_backend.accounts.model.UserReminder;
import by.bsuir.docflow.docflow_backend.accounts.model.UserProfileDetails;
import by.bsuir.docflow.docflow_backend.accounts.repository.AppUserRepository;
import by.bsuir.docflow.docflow_backend.accounts.repository.UserReminderRepository;
import by.bsuir.docflow.docflow_backend.accounts.repository.UserProfileDetailsRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Base64;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** обновляет данные профиля и управляет личными напоминаниями. */
@Service
public class ProfileService {

    private final AppUserRepository userRepository;

    private final UserReminderRepository reminderRepository;
    private final UserProfileDetailsRepository detailsRepository;
    private static final int MAX_PHOTO_BYTES = 2 * 1024 * 1024;
    private static final Pattern PHOTO_URL = Pattern.compile("^data:(image/(?:jpeg|png|webp));base64,([A-Za-z0-9+/]+={0,2})$");


    public ProfileService(
            AppUserRepository userRepository,
            UserReminderRepository reminderRepository,
            UserProfileDetailsRepository detailsRepository
    ) {
        this.userRepository =
                userRepository;

        this.reminderRepository =
                reminderRepository;
        this.detailsRepository = detailsRepository;
    }

    @Transactional(readOnly = true)
    public ProfileDetailsResponse getDetails(Long userId) {
        getActiveUser(userId);
        return detailsRepository.findById(userId)
                .map(this::toDetailsResponse)
                .orElse(new ProfileDetailsResponse("", "", "", "", ""));
    }

    @Transactional
    public ProfileDetailsResponse updateDetails(Long userId, ProfileDetailsRequest request) {
        getActiveUser(userId);
        UserProfileDetails details = detailsRepository.findById(userId).orElseGet(UserProfileDetails::new);
        details.setUserId(userId);
        details.setPhone(trim(request.phone()));
        details.setPosition(trim(request.position()));
        details.setDepartment(trim(request.department()));
        details.setContactEmail(trim(request.contactEmail()));
        String photo = request.photoDataUrl();
        if (photo == null || photo.isBlank()) {
            details.setPhotoBytes(null);
            details.setPhotoContentType(null);
        } else {
            if (photo.length() > MAX_PHOTO_BYTES * 4L / 3 + 64) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Фото не должно превышать 2 МБ");
            }
            Matcher matcher = PHOTO_URL.matcher(photo);
            if (!matcher.matches() || matcher.group(2).length() > 4 * ((MAX_PHOTO_BYTES + 2) / 3)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Выберите JPG, PNG или WebP до 2 МБ");
            }
            byte[] bytes;
            try { bytes = Base64.getDecoder().decode(matcher.group(2)); }
            catch (IllegalArgumentException ex) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Некорректное фото"); }
            if (bytes.length > MAX_PHOTO_BYTES || !matchesSignature(matcher.group(1), bytes)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Некорректный формат или размер фото");
            }
            details.setPhotoBytes(bytes);
            details.setPhotoContentType(matcher.group(1));
        }
        return toDetailsResponse(detailsRepository.save(details));
    }

    private boolean matchesSignature(String type, byte[] data) {
        return switch (type) {
            case "image/png" -> startsWith(data, new byte[]{(byte)137, 80, 78, 71, 13, 10, 26, 10});
            case "image/jpeg" -> startsWith(data, new byte[]{(byte)255, (byte)216, (byte)255});
            case "image/webp" -> data.length >= 12 && startsWith(data, new byte[]{82, 73, 70, 70})
                    && Arrays.equals(Arrays.copyOfRange(data, 8, 12), new byte[]{87, 69, 66, 80});
            default -> false;
        };
    }

    private boolean startsWith(byte[] data, byte[] prefix) {
        return data.length >= prefix.length && Arrays.equals(Arrays.copyOf(data, prefix.length), prefix);
    }

    private String trim(String value) { return value == null ? "" : value.trim(); }

    private ProfileDetailsResponse toDetailsResponse(UserProfileDetails details) {
        String photo = details.getPhotoBytes() == null ? "" : "data:" + details.getPhotoContentType()
                + ";base64," + Base64.getEncoder().encodeToString(details.getPhotoBytes());
        return new ProfileDetailsResponse(details.getPhone(), details.getPosition(),
                details.getDepartment(), details.getContactEmail(), photo);
    }


    @Transactional
    public CurrentUserResponse updateFullName(
            Long userId,
            UpdateUserFullNameRequest request
    ) {

        AppUser user =
                getActiveUser(
                        userId
                );

        String fullName =
                request
                        .fullName()
                        .trim();

        user.setFullName(
                fullName
        );

        userRepository.save(
                user
        );

        return toCurrentUserResponse(
                user
        );
    }


    @Transactional(readOnly = true)
    public List<UserReminderResponse> getReminders(
            Long userId
    ) {

        getActiveUser(
                userId
        );

        return reminderRepository
                .findAllByUser_IdOrderByCreatedAtDesc(
                        userId
                )
                .stream()
                .map(
                        this::toReminderResponse
                )
                .toList();
    }


    @Transactional
    /** создаёт личное напоминание для текущего пользователя. */
    public UserReminderResponse createReminder(
            Long userId,
            CreateReminderRequest request
    ) {

        AppUser user =
                getActiveUser(
                        userId
                );

        UserReminder reminder =
                new UserReminder();

        reminder.setUser(
                user
        );

        reminder.setText(
                request
                        .text()
                        .trim()
        );
        reminder.setDueDate(request.dueDate());
        reminder.setAssignee(trim(request.assignee()));

        return toReminderResponse(
                reminderRepository.save(
                        reminder
                )
        );
    }

    @Transactional
    public UserReminderResponse updateReminder(Long userId, Long reminderId, UpdateReminderRequest request) {
        UserReminder reminder = ownedReminder(userId, reminderId);
        reminder.setCompleted(request.completed());
        reminder.setDueDate(request.dueDate());
        reminder.setAssignee(trim(request.assignee()));
        return toReminderResponse(reminderRepository.save(reminder));
    }


    @Transactional
    public void deleteReminder(
            Long userId,
            Long reminderId
    ) {

        UserReminder reminder = ownedReminder(userId, reminderId);

        reminderRepository.delete(
                reminder
        );
    }

    private UserReminder ownedReminder(Long userId, Long reminderId) {
        getActiveUser(userId);
        UserReminder reminder = reminderRepository.findById(reminderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Напоминание не найдено"));
        if (!reminder.getUser().getId().equals(userId))
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Напоминание не найдено");
        return reminder;
    }


    private AppUser getActiveUser(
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
                    "Учетная запись отключена"
            );
        }

        return user;
    }


    private CurrentUserResponse toCurrentUserResponse(
            AppUser user
    ) {

        return new CurrentUserResponse(
                user.getId(),
                user.getLogin(),
                user.getFullName(),
                user.getEmail(),
                user.getRole().getCode()
        );
    }


    private UserReminderResponse toReminderResponse(
            UserReminder reminder
    ) {

        return new UserReminderResponse(
                reminder.getId(),
                reminder.getText(),
                reminder.getCreatedAt(),
                reminder.getDueDate(),
                reminder.getAssignee(),
                reminder.isCompleted()
        );
    }
}
