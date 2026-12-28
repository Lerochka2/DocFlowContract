package by.bsuir.docflow.docflow_backend.workflow.repository;

import by.bsuir.docflow.docflow_backend.workflow.model.ClassificationFeedback;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Pageable;
import java.util.List;

/** хранит структурированные подтверждения и исправления типов документов. */
public interface ClassificationFeedbackRepository extends JpaRepository<ClassificationFeedback, Long> {
    List<ClassificationFeedback> findByIdLessThanOrderByIdDesc(Long beforeId, Pageable pageable);
}
