package by.bsuir.docflow.docflow_backend.documents.batch;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/** принимает пакет PDF и показывает его сохранённое состояние владельцу. */
@RestController
@RequestMapping("/api/document-batches")
public class DocumentBatchController {
    private final DocumentBatchService batches;

    public DocumentBatchController(DocumentBatchService batches) { this.batches = batches; }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public DocumentBatchService.Batch create(@RequestPart("files") MultipartFile[] files,
                                             @AuthenticationPrincipal Jwt jwt) {
        return batches.create(files, owner(jwt));
    }

    @GetMapping
    public List<DocumentBatchService.Batch> recent(@AuthenticationPrincipal Jwt jwt) {
        return batches.recent(owner(jwt));
    }

    @GetMapping("/{id}")
    public DocumentBatchService.Batch get(@PathVariable long id, @AuthenticationPrincipal Jwt jwt) {
        return batches.get(id, owner(jwt));
    }

    @PostMapping("/{id}/items/{itemId}/retry")
    public DocumentBatchService.Batch retry(@PathVariable long id, @PathVariable long itemId,
                                            @AuthenticationPrincipal Jwt jwt) {
        return batches.retry(id, itemId, owner(jwt));
    }

    private long owner(Jwt jwt) {
        Number id = jwt.getClaim("userId");
        if (id == null) throw new IllegalStateException("JWT не содержит идентификатор пользователя");
        return id.longValue();
    }
}
