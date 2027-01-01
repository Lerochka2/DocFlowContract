package by.bsuir.docflow.docflow_backend.documents.dto;

import java.util.List;

/** A bounded page of documents and the total number of matching records. */
public record DocumentWorkspacePageResponse(
        List<DocumentWorkspaceItemResponse> items,
        long total,
        int page,
        int size
) { }
