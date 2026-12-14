package by.bsuir.docflow.docflow_backend.documents.repository;

import by.bsuir.docflow.docflow_backend.documents.model.StoredFile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/** выполняет запросы к базе данных для сохранённых файлов. */
public interface StoredFileRepository
        extends JpaRepository<StoredFile, Long> {

    boolean existsBySha256Checksum(
            String sha256Checksum
    );

    Optional<StoredFile>
    findFirstBySha256Checksum(
            String sha256Checksum
    );
}