package by.bsuir.docflow.docflow_backend.workflow.repository;

import by.bsuir.docflow.docflow_backend.workflow.model.DocumentRoute;
import by.bsuir.docflow.docflow_backend.workflow.model.enums.RoutingStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/** выполняет запросы к базе данных для маршрутов документов. */
public interface DocumentRouteRepository
        extends JpaRepository<DocumentRoute, Long> {

    List<DocumentRoute>
    findByDocumentIdOrderByCreatedAtDesc(
            Long documentId
    );

    Optional<DocumentRoute>
    findFirstByDocumentIdOrderByCreatedAtDesc(
            Long documentId
    );

    Optional<DocumentRoute>
    findFirstByDocumentIdAndRoutingStatusOrderByCreatedAtDesc(
            Long documentId,
            RoutingStatus routingStatus
    );
}