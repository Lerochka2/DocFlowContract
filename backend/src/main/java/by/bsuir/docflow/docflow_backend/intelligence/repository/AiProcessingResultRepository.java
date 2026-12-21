package by.bsuir.docflow.docflow_backend.intelligence.repository;

import by.bsuir.docflow.docflow_backend.intelligence.model.AiProcessingResult;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/** выполняет запросы к базе данных для результатов AI-обработки. */
public interface AiProcessingResultRepository
        extends JpaRepository<AiProcessingResult, Long> {

    List<AiProcessingResult>
    findByDocumentIdOrderByCreatedAtDesc(Long documentId);

    Optional<AiProcessingResult>
    findFirstByDocumentIdOrderByCreatedAtDesc(Long documentId);

    Optional<AiProcessingResult>
    findFirstByDocumentIdAndSourceFileIdOrderByCreatedAtDescIdDesc(Long documentId, Long sourceFileId);
}
