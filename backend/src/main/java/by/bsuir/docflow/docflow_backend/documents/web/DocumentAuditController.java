package by.bsuir.docflow.docflow_backend.documents.web;

import by.bsuir.docflow.docflow_backend.documents.dto.DocumentAuditEventResponse;
import by.bsuir.docflow.docflow_backend.documents.service.DocumentAuditService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** отдаёт историю действий с документом. */
@RestController
@RequestMapping("/api/documents")
public class DocumentAuditController {

    private final DocumentAuditService documentAuditService;

    public DocumentAuditController(
            DocumentAuditService documentAuditService
    ) {
        this.documentAuditService =
                documentAuditService;
    }

    @GetMapping("/{documentId}/audit")
    public List<DocumentAuditEventResponse> getAuditHistory(
            @PathVariable Long documentId
    ) {

        return documentAuditService
                .getHistory(
                        documentId
                );
    }
}