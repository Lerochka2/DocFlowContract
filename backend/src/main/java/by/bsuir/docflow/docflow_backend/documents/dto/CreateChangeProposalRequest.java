package by.bsuir.docflow.docflow_backend.documents.dto;

/** принимает предлагаемую замену фрагмента PDF. */
public record CreateChangeProposalRequest(Long versionId, Integer pageNumber,
                                          String originalText, String proposedText, String reason) { }
