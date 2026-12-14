package by.bsuir.docflow.docflow_backend.workflow.dto;

import java.time.LocalDateTime;

/** передаёт направление и обоснование маршрута документа. */
public record DocumentRouteResponse(
        Long routeId,
        Long documentId,
        String documentType,
        String routingTarget,
        String routingStatus,
        String routingReason,
        LocalDateTime routedAt,
        LocalDateTime createdAt
) {
}