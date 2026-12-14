package by.bsuir.docflow.docflow_backend.documents.repository;

import by.bsuir.docflow.docflow_backend.documents.model.DocumentAuditEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/** выполняет запросы к базе данных для событий истории документов. */
public interface DocumentAuditEventRepository
        extends JpaRepository<DocumentAuditEvent, Long> {

    List<DocumentAuditEvent>
    findByDocument_IdOrderByCreatedAtAsc(
            Long documentId
    );
}