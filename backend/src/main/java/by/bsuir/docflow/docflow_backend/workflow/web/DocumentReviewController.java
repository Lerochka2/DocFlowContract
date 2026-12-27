package by.bsuir.docflow.docflow_backend.workflow.web;

import by.bsuir.docflow.docflow_backend.workflow.dto.ManualReviewRequest;
import by.bsuir.docflow.docflow_backend.workflow.dto.ManualReviewResponse;
import by.bsuir.docflow.docflow_backend.workflow.service.DocumentReviewService;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

/** принимает результат ручной проверки документа. */
@RestController
@RequestMapping("/api/documents")
public class DocumentReviewController {

    private final DocumentReviewService documentReviewService;

    public DocumentReviewController(
            DocumentReviewService documentReviewService
    ) {
        this.documentReviewService =
                documentReviewService;
    }

    @PostMapping("/{documentId}/review")
    /** принимает подтверждённый тип после ручной проверки. */
    public ManualReviewResponse review(
            @PathVariable Long documentId,
            @RequestBody ManualReviewRequest request,
            @AuthenticationPrincipal Jwt jwt
    ) {
        Number reviewerId = jwt.getClaim("userId");
        if (reviewerId == null) {
            throw new IllegalStateException("JWT не содержит идентификатор пользователя");
        }
        return documentReviewService.review(
                documentId,
                request,
                reviewerId.longValue()
        );
    }
}
