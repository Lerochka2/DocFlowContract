package by.bsuir.docflow.docflow_backend.sed.repository;

import by.bsuir.docflow.docflow_backend.sed.model.SedDispatch;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/** выполняет запросы к базе данных для отправок в СЭД. */
public interface SedDispatchRepository
        extends JpaRepository<SedDispatch, Long> {

    List<SedDispatch>
    findByDocumentIdOrderByCreatedAtDesc(
            Long documentId
    );

    Optional<SedDispatch>
    findFirstByDocumentIdOrderByCreatedAtDesc(
            Long documentId
    );
}