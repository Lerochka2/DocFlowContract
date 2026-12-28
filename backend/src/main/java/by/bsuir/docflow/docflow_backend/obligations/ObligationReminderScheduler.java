package by.bsuir.docflow.docflow_backend.obligations;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** ежедневно запускает напоминания о подтверждённых обязательствах. */
@Component
@ConditionalOnProperty(name = "docflow.obligations.reminders.enabled", havingValue = "true", matchIfMissing = true)
public class ObligationReminderScheduler {
    private final ObligationReminderService service;

    public ObligationReminderScheduler(ObligationReminderService service) { this.service = service; }

    @Scheduled(cron = "${docflow.obligations.reminders.cron:0 0 8 * * *}")
    public void run() { service.sendUpcomingReminders(); }
}
