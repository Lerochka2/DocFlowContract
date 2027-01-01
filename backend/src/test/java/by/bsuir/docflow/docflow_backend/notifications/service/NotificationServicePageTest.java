package by.bsuir.docflow.docflow_backend.notifications.service;

import by.bsuir.docflow.docflow_backend.accounts.model.AppUser;
import by.bsuir.docflow.docflow_backend.accounts.repository.AppUserRepository;
import by.bsuir.docflow.docflow_backend.notifications.model.UserNotification;
import by.bsuir.docflow.docflow_backend.notifications.model.enums.NotificationType;
import by.bsuir.docflow.docflow_backend.notifications.repository.UserNotificationRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class NotificationServicePageTest {
    private final UserNotificationRepository repository = mock(UserNotificationRepository.class);
    private final AppUserRepository users = mock(AppUserRepository.class);
    private final NotificationService service = new NotificationService(repository, users);

    @AfterEach void clearAuthentication() { SecurityContextHolder.clearContext(); }

    @Test void listsOnlyCurrentUsersRequestedPage() {
        var user = mock(AppUser.class);
        when(user.getId()).thenReturn(7L);
        when(users.findByLogin("me")).thenReturn(Optional.of(user));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("me", "", List.of()));
        var notification = new UserNotification();
        notification.setNotificationType(NotificationType.DOCUMENT_ASSIGNED);
        notification.setTitle("Assigned");
        notification.setMessage("Review");
        when(repository.findByUserIdOrderByCreatedAtDescIdDesc(7L, PageRequest.of(1, 20)))
                .thenReturn(new PageImpl<>(List.of(notification), PageRequest.of(1, 20), 21));

        var page = service.getCurrentUserNotifications(1, 20);
        assertEquals(1, page.getNumber());
        assertEquals(21, page.getTotalElements());
        assertEquals("Assigned", page.getContent().getFirst().getTitle());
    }

    @Test void rejectsUnboundedPageSize() {
        var error = assertThrows(ResponseStatusException.class,
                () -> service.getCurrentUserNotifications(0, 101));
        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verifyNoInteractions(repository);
    }
}
