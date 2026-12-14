package by.bsuir.docflow.docflow_backend.workflow.web;

import by.bsuir.docflow.docflow_backend.workflow.dto.DocumentDecisionRequest;
import by.bsuir.docflow.docflow_backend.workflow.dto.DocumentDecisionResponse;
import by.bsuir.docflow.docflow_backend.workflow.service.DocumentDecisionService;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** принимает решения по документу и выдаёт историю решений. */
@RestController
@RequestMapping("/api/documents")
public class DocumentDecisionController {

    private final DocumentDecisionService documentDecisionService;


    public DocumentDecisionController(
            DocumentDecisionService documentDecisionService
    ) {

        this.documentDecisionService =
                documentDecisionService;
    }


    @PostMapping("/{documentId}/decision")
    /** принимает решение пользователя по документу. */
    public DocumentDecisionResponse decide(
            @PathVariable Long documentId,
            @RequestBody DocumentDecisionRequest request
    ) {

        return documentDecisionService
                .decide(
                        documentId,
                        request
                );
    }


    @GetMapping("/{documentId}/decisions")
    public List<DocumentDecisionResponse> getHistory(
            @PathVariable Long documentId
    ) {

        return documentDecisionService
                .getHistory(
                        documentId
                );
    }
}