package by.bsuir.docflow.docflow_backend.documents.web;

import by.bsuir.docflow.docflow_backend.documents.dto.DocumentWorkspacePageResponse;
import by.bsuir.docflow.docflow_backend.documents.service.DocumentWorkspaceService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** отдаёт список документов с поиском и фильтрацией. */
@RestController
@RequestMapping("/api/workspace")
public class DocumentWorkspaceController {

    private final DocumentWorkspaceService documentWorkspaceService;

    public DocumentWorkspaceController(
            DocumentWorkspaceService documentWorkspaceService
    ) {
        this.documentWorkspaceService =
                documentWorkspaceService;
    }

    @GetMapping("/documents")
    public DocumentWorkspacePageResponse getDocuments(
            @RequestParam(required = false)
            String query,

            @RequestParam(required = false)
            String type,

            @RequestParam(required = false)
            String status,

            @RequestParam(required = false)
            String expirationStatus,

            @RequestParam(defaultValue = "0") int page,

            @RequestParam(defaultValue = "25") int size
    ) {
        return documentWorkspaceService.search(
                query,
                type,
                status,
                expirationStatus,
                page,
                size
        );
    }
}
