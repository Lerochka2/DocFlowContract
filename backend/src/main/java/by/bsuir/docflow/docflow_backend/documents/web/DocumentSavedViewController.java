package by.bsuir.docflow.docflow_backend.documents.web;

import by.bsuir.docflow.docflow_backend.documents.dto.DocumentSavedViewRequest;
import by.bsuir.docflow.docflow_backend.documents.dto.DocumentSavedViewResponse;
import by.bsuir.docflow.docflow_backend.documents.service.DocumentSavedViewService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/workspace/document-views")
public class DocumentSavedViewController {
    private final DocumentSavedViewService service;

    public DocumentSavedViewController(DocumentSavedViewService service) { this.service = service; }

    @GetMapping
    public List<DocumentSavedViewResponse> list(@AuthenticationPrincipal Jwt jwt) {
        return service.list(userId(jwt));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public DocumentSavedViewResponse create(@AuthenticationPrincipal Jwt jwt,
                                            @RequestBody DocumentSavedViewRequest request) {
        return service.create(userId(jwt), request);
    }

    @DeleteMapping("/{viewId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable Long viewId) {
        service.delete(userId(jwt), viewId);
    }

    private Long userId(Jwt jwt) {
        Number id = jwt == null ? null : jwt.getClaim("userId");
        if (id == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        return id.longValue();
    }
}
