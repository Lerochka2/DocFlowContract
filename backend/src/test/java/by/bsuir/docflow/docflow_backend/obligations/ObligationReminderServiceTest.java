package by.bsuir.docflow.docflow_backend.obligations;

import by.bsuir.docflow.docflow_backend.accounts.model.AppUser;
import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.StoredFile;
import by.bsuir.docflow.docflow_backend.notifications.model.enums.NotificationType;
import by.bsuir.docflow.docflow_backend.notifications.service.NotificationService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ObligationReminderServiceTest {
    @Test
    void notifiesOnlyConfirmedCurrentUncompletedTasks() {
        var repository = mock(ObligationRepository.class);
        var notifications = mock(NotificationService.class);
        var recipient = new AppUser();
        var source = new Document();
        ReflectionTestUtils.setField(source, "id", 5L);
        var file = new StoredFile();
        ReflectionTestUtils.setField(file, "id", 9L);
        source.setFile(file);
        var active = obligation(1L, source, 9L, recipient);
        var stale = obligation(2L, source, 8L, recipient);
        var done = obligation(3L, source, 9L, recipient);
        done.setCompletedAt(java.time.LocalDateTime.now());
        when(repository.findByStatusAndDueDateLessThanEqualOrderByDueDateAsc(
                eq(ObligationStatus.CONFIRMED), any(LocalDate.class)))
                .thenReturn(List.of(active, stale, done));

        new ObligationReminderService(repository, notifications).sendUpcomingReminders();

        verify(notifications, times(1)).createNotification(eq(recipient), eq(source),
                eq(NotificationType.OBLIGATION_DUE_SOON), anyString(), anyString(),
                eq("/documents/5"), anyString(), eq("OBLIGATION_DUE_SOON:1:" + LocalDate.now().plusDays(2)));
    }

    private ContractObligation obligation(Long id, Document source, Long fileId, AppUser reviewer) {
        var obligation = new ContractObligation();
        ReflectionTestUtils.setField(obligation, "id", id);
        obligation.setSourceDocument(source); obligation.setContractDocument(source);
        obligation.setSourceFileId(fileId); obligation.setReviewedBy(reviewer);
        obligation.setKind(ObligationKind.PAYMENT);
        obligation.setDueDate(LocalDate.now().plusDays(2));
        obligation.setStatus(ObligationStatus.CONFIRMED);
        return obligation;
    }
}
