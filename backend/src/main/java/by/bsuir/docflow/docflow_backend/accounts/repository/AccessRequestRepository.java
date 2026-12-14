package by.bsuir.docflow.docflow_backend.accounts.repository;

import by.bsuir.docflow.docflow_backend.accounts.model.AccessRequest;
import org.springframework.data.jpa.repository.*;
import jakarta.persistence.LockModeType;
import java.util.*;
/** выполняет запросы к базе данных для запросов на доступ. */
public interface AccessRequestRepository extends JpaRepository<AccessRequest,Long> {
    List<AccessRequest> findAllByOrderByCreatedAtDesc();
    long countByStatus(String status);
    boolean existsByEmailAndStatus(String email,String status);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from AccessRequest a where a.id = :id")
    Optional<AccessRequest> findLockedById(Long id);
}
