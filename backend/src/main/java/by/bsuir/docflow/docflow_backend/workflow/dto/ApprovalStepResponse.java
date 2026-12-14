package by.bsuir.docflow.docflow_backend.workflow.dto;

import java.time.LocalDateTime;

/** передаёт состояние, исполнителя и сроки этапа согласования. */
public record ApprovalStepResponse(

        Long stepId,

        Long documentId,

        String documentNumber,

        String documentType,

        String documentStatus,

        Long documentVersionId,

        Integer documentVersionNumber,

        Integer stepOrder,

        String roleCode,

        String status,

        String routingReason,

        Long assignedUserId,

        String assignedUserFullName,

        String comment,

        LocalDateTime dueAt,

        LocalDateTime startedAt,

        LocalDateTime completedAt,

        Long completedByUserId,

        String completedByUserFullName,

        LocalDateTime createdAt
) {
}