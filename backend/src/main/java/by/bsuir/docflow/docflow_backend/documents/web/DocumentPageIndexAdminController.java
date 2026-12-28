package by.bsuir.docflow.docflow_backend.documents.web;

import by.bsuir.docflow.docflow_backend.documents.dto.DocumentPageIndexResponse;
import by.bsuir.docflow.docflow_backend.documents.service.DocumentPageReindexService;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** даёт администратору безопасный способ восстановить поиск по ранее загруженному PDF. */
@RestController
@RequestMapping("/api/admin/document-page-index")
public class DocumentPageIndexAdminController {
    private final DocumentPageReindexService service;

    public DocumentPageIndexAdminController(DocumentPageReindexService service) {
        this.service = service;
    }

    @PostMapping("/{documentId}/rebuild")
    public DocumentPageIndexResponse rebuild(@PathVariable Long documentId) {
        return service.reindex(documentId);
    }
}
