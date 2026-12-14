package by.bsuir.docflow.docflow_backend.documents.web;

import by.bsuir.docflow.docflow_backend.documents.dto.DocumentCommentRequest;
import by.bsuir.docflow.docflow_backend.documents.dto.DocumentCommentResponse;
import by.bsuir.docflow.docflow_backend.documents.service.DocumentCommentService;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** принимает и выдаёт комментарии к документу. */
@RestController
@RequestMapping("/api/documents")
public class DocumentCommentController {

    private final DocumentCommentService documentCommentService;

    public DocumentCommentController(
            DocumentCommentService documentCommentService
    ) {
        this.documentCommentService =
                documentCommentService;
    }

    @GetMapping("/{documentId}/comments")
    public List<DocumentCommentResponse> getComments(
            @PathVariable Long documentId
    ) {

        return documentCommentService
                .getComments(
                        documentId
                );
    }

    @PostMapping("/{documentId}/comments")
    public DocumentCommentResponse addComment(
            @PathVariable Long documentId,
            @RequestBody DocumentCommentRequest request
    ) {

        return documentCommentService
                .addComment(
                        documentId,
                        request
                );
    }
}