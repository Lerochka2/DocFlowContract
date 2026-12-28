package by.bsuir.docflow.docflow_backend.obligations;

import org.springframework.web.bind.annotation.*;
import java.util.List;

/** показывает сроки и принимает решение специалиста по каждому предложению. */
@RestController
@RequestMapping("/api/documents/{documentId}/obligations")
public class ObligationController {
    private final ObligationService service;

    public ObligationController(ObligationService service) { this.service = service; }

    @GetMapping
    public List<ObligationResponse> list(@PathVariable Long documentId) {
        return service.list(documentId);
    }

    @PostMapping("/{obligationId}/confirm")
    public ObligationResponse confirm(@PathVariable Long documentId, @PathVariable Long obligationId,
                                      @RequestBody ConfirmObligationRequest request) {
        return service.confirm(documentId, obligationId, request);
    }

    @PostMapping("/{obligationId}/reject")
    public ObligationResponse reject(@PathVariable Long documentId, @PathVariable Long obligationId) {
        return service.reject(documentId, obligationId);
    }

    @PostMapping("/{obligationId}/complete")
    public ObligationResponse complete(@PathVariable Long documentId, @PathVariable Long obligationId) {
        return service.complete(documentId, obligationId);
    }
}
