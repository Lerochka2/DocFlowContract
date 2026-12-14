package by.bsuir.docflow.docflow_backend.notifications.dto;

/** передаёт количество непрочитанных уведомлений. */
public class NotificationUnreadCountResponse {

    private long unreadCount;

    public NotificationUnreadCountResponse(
            long unreadCount
    ) {
        this.unreadCount = unreadCount;
    }

    public long getUnreadCount() {
        return unreadCount;
    }

    public void setUnreadCount(
            long unreadCount
    ) {
        this.unreadCount = unreadCount;
    }
}
