package by.bsuir.docflow.docflow_backend.notifications.web;

import by.bsuir.docflow.docflow_backend.notifications.dto.NotificationResponse;
import by.bsuir.docflow.docflow_backend.notifications.dto.NotificationPageResponse;
import by.bsuir.docflow.docflow_backend.notifications.dto.NotificationUnreadCountResponse;
import by.bsuir.docflow.docflow_backend.notifications.service.NotificationService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;


/** отдаёт уведомления и отмечает их прочитанными. */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(
            NotificationService notificationService
    ) {
        this.notificationService =
                notificationService;
    }

    @GetMapping
    public NotificationPageResponse getNotifications(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {

        return NotificationPageResponse.from(notificationService
                .getCurrentUserNotifications(page, size));
    }

    @GetMapping("/unread-count")
    public NotificationUnreadCountResponse getUnreadCount() {

        return new NotificationUnreadCountResponse(
                notificationService.getUnreadCount()
        );
    }

    @PatchMapping("/{notificationId}/read")
    public NotificationResponse markAsRead(
            @PathVariable Long notificationId
    ) {

        return notificationService
                .markAsRead(notificationId);
    }

    @PatchMapping("/read-all")
    public ResponseEntity<Void> markAllAsRead() {

        notificationService.markAllAsRead();

        return ResponseEntity.noContent().build();
    }
}
