package by.bsuir.docflow.docflow_backend.documents.repository;

import by.bsuir.docflow.docflow_backend.documents.model.DocumentLink;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/** выполняет запросы к базе данных для связей документов с договорами. */
public interface DocumentLinkRepository
        extends JpaRepository<DocumentLink, Long> {

    Optional<DocumentLink>
    findByChildDocumentId(
            Long childDocumentId
    );

    boolean existsByChildDocumentId(
            Long childDocumentId
    );

    List<DocumentLink>
    findByContractDocumentIdOrderByCreatedAtDesc(
            Long contractDocumentId
    );
}