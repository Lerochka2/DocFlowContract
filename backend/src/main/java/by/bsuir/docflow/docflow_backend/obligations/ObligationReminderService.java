package by.bsuir.docflow.docflow_backend.obligations;

import by.bsuir.docflow.docflow_backend.accounts.model.AppUser;
import by.bsuir.docflow.docflow_backend.notifications.model.enums.NotificationType;
import by.bsuir.docflow.docflow_backend.notifications.service.NotificationService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/** напоминает ответственному только о действующих подтверждённых сроках. */
@Service
public class ObligationReminderService {
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private final ObligationRepository repository;
    private final NotificationService notifications;

    public ObligationReminderService(ObligationRepository repository, NotificationService notifications) {
        this.repository = repository;
        this.notifications = notifications;
    }

    @Transactional
    public void sendUpcomingReminders() {
        LocalDate today = LocalDate.now();
        for (ContractObligation item : repository.findByStatusAndDueDateLessThanEqualOrderByDueDateAsc(
                ObligationStatus.CONFIRMED, today.plusDays(7))) {
            if (item.getCompletedAt() != null || item.getSourceDocument().getFile() == null
                    || !item.getSourceFileId().equals(item.getSourceDocument().getFile().getId())) continue;
            AppUser recipient = item.getReviewedBy();
            if (recipient == null) continue;
            boolean overdue = item.getDueDate().isBefore(today);
            NotificationType type = overdue ? NotificationType.OBLIGATION_OVERDUE
                    : NotificationType.OBLIGATION_DUE_SOON;
            String label = switch (item.getKind()) {
                case PAYMENT -> "оплаты";
                case DELIVERY -> "поставки";
                case VALIDITY -> "действия договора";
            };
            String title = overdue ? "Срок " + label + " просрочен" : "Приближается срок " + label;
            String message = "Подтверждённый срок: " + item.getDueDate().format(DATE_FORMAT)
                    + ". Проверьте исполнение по документу и отметьте задачу завершённой.";
            notifications.createNotification(recipient, item.getContractDocument(), type,
                    title, message, "/documents/" + item.getContractDocument().getId(),
                    "Открыть обязательство", type.name() + ":" + item.getId() + ":" + item.getDueDate());
        }
    }
}
