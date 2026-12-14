package by.bsuir.docflow.docflow_backend.documents.repository;

import by.bsuir.docflow.docflow_backend.documents.model.Document;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/** выполняет запросы к базе данных для документов. */
public interface DocumentRepository
        extends JpaRepository<Document, Long> {

    List<Document>
    findAllByOrderByCreatedAtDesc();

    Optional<Document>
    findByFileId(
            Long fileId
    );
}