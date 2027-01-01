package by.bsuir.docflow.docflow_backend.notifications.repository;

import by.bsuir.docflow.docflow_backend.notifications.model.UserNotification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

/** выполняет запросы к базе данных для уведомлений. */
public interface UserNotificationRepository
        extends JpaRepository<UserNotification, Long> {

    List<UserNotification>
    findByUserIdOrderByCreatedAtDesc(Long userId);

    Page<UserNotification> findByUserIdOrderByCreatedAtDescIdDesc(Long userId, Pageable pageable);

    Optional<UserNotification>
    findByIdAndUserId(Long id, Long userId);

    long countByUserIdAndReadFalse(Long userId);

    List<UserNotification>
    findByUserIdAndReadFalse(Long userId);

    boolean existsByUserIdAndDedupKey(
            Long userId,
            String dedupKey
    );
}
