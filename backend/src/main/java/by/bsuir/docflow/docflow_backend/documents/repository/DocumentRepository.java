package by.bsuir.docflow.docflow_backend.documents.repository;

import by.bsuir.docflow.docflow_backend.documents.model.Document;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from Document d where d.id = :id")
    Optional<Document> findByIdForUpdate(@Param("id") Long id);

    @Query("select d from Document d join fetch d.file where d.id = :id")
    Optional<Document> findWithFileById(@Param("id") Long id);
}
