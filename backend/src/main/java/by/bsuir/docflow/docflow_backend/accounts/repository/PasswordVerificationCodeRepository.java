package by.bsuir.docflow.docflow_backend.accounts.repository;

import by.bsuir.docflow.docflow_backend.accounts.model.PasswordVerificationCode;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/** выполняет запросы к базе данных для кодов подтверждения пароля. */
public interface PasswordVerificationCodeRepository
        extends JpaRepository<
                PasswordVerificationCode,
                Long
        > {

    Optional<PasswordVerificationCode>
    findTopByUser_IdOrderByCreatedAtDesc(
            Long userId
    );

    Optional<PasswordVerificationCode>
    findTopByUser_IdAndUsedFalseOrderByCreatedAtDesc(
            Long userId
    );

    List<PasswordVerificationCode>
    findByUser_IdAndUsedFalse(
            Long userId
    );
}