package by.bsuir.docflow.docflow_backend.workflow.dto;

import by.bsuir.docflow.docflow_backend.workflow.model.enums.DocumentDecision;

/** принимает решение пользователя и пояснение к нему. */
public record DocumentDecisionRequest(
        DocumentDecision decision,
        String comment
) {
}