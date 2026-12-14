package by.bsuir.docflow.docflow_backend.accounts.repository;

import by.bsuir.docflow.docflow_backend.accounts.model.UserReminder;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/** выполняет запросы к базе данных для личных напоминаний. */
public interface UserReminderRepository
        extends JpaRepository<UserReminder, Long> {

    List<UserReminder>
    findAllByUser_IdOrderByCreatedAtDesc(
            Long userId
    );
}