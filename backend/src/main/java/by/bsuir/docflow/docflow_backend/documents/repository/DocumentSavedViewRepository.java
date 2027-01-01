package by.bsuir.docflow.docflow_backend.documents.repository;

import by.bsuir.docflow.docflow_backend.documents.model.DocumentSavedView;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DocumentSavedViewRepository extends JpaRepository<DocumentSavedView, Long> {
    List<DocumentSavedView> findByUserIdOrderByNameAscIdAsc(Long userId);
    Optional<DocumentSavedView> findByIdAndUserId(Long id, Long userId);
}
