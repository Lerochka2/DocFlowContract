package by.bsuir.docflow.docflow_backend.workflow.repository;

import by.bsuir.docflow.docflow_backend.workflow.model.ClassificationFeedback;
import org.springframework.data.jpa.repository.JpaRepository;

/** хранит структурированные подтверждения и исправления типов документов. */
public interface ClassificationFeedbackRepository extends JpaRepository<ClassificationFeedback, Long> {
}
