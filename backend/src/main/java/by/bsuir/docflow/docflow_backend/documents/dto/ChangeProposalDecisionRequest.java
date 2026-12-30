package by.bsuir.docflow.docflow_backend.documents.dto;

/** принимает решение специалиста по предложенной правке. */
public record ChangeProposalDecisionRequest(String decision, String comment) { }
