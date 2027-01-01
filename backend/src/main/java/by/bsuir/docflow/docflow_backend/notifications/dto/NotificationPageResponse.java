package by.bsuir.docflow.docflow_backend.notifications.dto;

import org.springframework.data.domain.Page;

import java.util.List;

/** Stable, bounded notification page contract. */
public record NotificationPageResponse(
        List<NotificationResponse> content,
        int number,
        int size,
        long totalElements,
        boolean last
) {
    public static NotificationPageResponse from(Page<NotificationResponse> page) {
        return new NotificationPageResponse(page.getContent(), page.getNumber(), page.getSize(),
                page.getTotalElements(), page.isLast());
    }
}
