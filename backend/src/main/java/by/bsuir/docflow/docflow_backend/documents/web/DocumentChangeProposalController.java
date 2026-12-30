package by.bsuir.docflow.docflow_backend.documents.web;

import by.bsuir.docflow.docflow_backend.documents.dto.ChangeProposalDecisionRequest;
import by.bsuir.docflow.docflow_backend.documents.dto.CreateChangeProposalRequest;
import by.bsuir.docflow.docflow_backend.documents.dto.DocumentChangeProposalResponse;
import by.bsuir.docflow.docflow_backend.documents.service.DocumentChangeProposalService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** выдаёт правки документа и принимает предложения и решения. */
@RestController
@RequestMapping("/api/documents/{documentId}/change-proposals")
public class DocumentChangeProposalController {
    private final DocumentChangeProposalService service;

    public DocumentChangeProposalController(DocumentChangeProposalService service) {
        this.service = service;
    }

    @GetMapping
    public List<DocumentChangeProposalResponse> list(@PathVariable Long documentId) {
        return service.list(documentId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public DocumentChangeProposalResponse create(@PathVariable Long documentId,
                                                 @RequestBody CreateChangeProposalRequest request) {
        return service.create(documentId, request);
    }

    @PostMapping("/{proposalId}/decision")
    public DocumentChangeProposalResponse decide(@PathVariable Long documentId,
                                                 @PathVariable Long proposalId,
                                                 @RequestBody ChangeProposalDecisionRequest request) {
        return service.decide(documentId, proposalId, request);
    }
}
