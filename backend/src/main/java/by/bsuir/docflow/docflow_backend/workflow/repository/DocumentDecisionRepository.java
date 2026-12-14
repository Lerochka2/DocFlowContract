package by.bsuir.docflow.docflow_backend.workflow.repository;

import by.bsuir.docflow.docflow_backend.workflow.model.DocumentDecisionRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/** выполняет запросы к базе данных для решений по документам. */
public interface DocumentDecisionRepository
        extends JpaRepository<DocumentDecisionRecord, Long> {

    List<DocumentDecisionRecord>
    findByDocument_IdOrderByCreatedAtAsc(
            Long documentId
    );
}