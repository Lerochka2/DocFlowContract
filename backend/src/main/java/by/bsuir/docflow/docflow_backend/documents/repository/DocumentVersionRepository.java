package by.bsuir.docflow.docflow_backend.documents.repository;

import by.bsuir.docflow.docflow_backend.documents.model.DocumentVersion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/** выполняет запросы к базе данных для версий документов. */
public interface DocumentVersionRepository
        extends JpaRepository<DocumentVersion, Long> {

    List<DocumentVersion>
    findByDocumentIdOrderByVersionNumberDesc(
            Long documentId
    );

    Optional<DocumentVersion>
    findFirstByDocumentIdOrderByVersionNumberDesc(
            Long documentId
    );

    Optional<DocumentVersion>
    findByDocumentIdAndVersionNumber(
            Long documentId,
            Integer versionNumber
    );

    Optional<DocumentVersion>
    findByDocumentIdAndFileId(
            Long documentId,
            Long fileId
    );
}