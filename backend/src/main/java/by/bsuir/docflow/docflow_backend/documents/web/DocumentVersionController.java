package by.bsuir.docflow.docflow_backend.documents.web;

import by.bsuir.docflow.docflow_backend.documents.dto.version.DocumentVersionResponse;
import by.bsuir.docflow.docflow_backend.documents.dto.version.DocumentVersionComparisonResponse;
import by.bsuir.docflow.docflow_backend.documents.dto.version.DocumentCorrectionPreviewResponse;
import by.bsuir.docflow.docflow_backend.documents.service.DocumentVersionComparisonService;
import by.bsuir.docflow.docflow_backend.documents.service.DocumentCorrectionPreviewService;
import by.bsuir.docflow.docflow_backend.documents.service.DocumentVersionService;

import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

/** управляет версиями документа и выдаёт их файлы. */
@RestController
@RequestMapping(
        "/api/documents/{documentId}/versions"
)
public class DocumentVersionController {

    private final DocumentVersionService documentVersionService;
    private final DocumentVersionComparisonService comparisonService;
    private final DocumentCorrectionPreviewService correctionPreviewService;


    public DocumentVersionController(
            DocumentVersionService documentVersionService,
            DocumentVersionComparisonService comparisonService,
            DocumentCorrectionPreviewService correctionPreviewService
    ) {
        this.documentVersionService =
                documentVersionService;
        this.comparisonService = comparisonService;
        this.correctionPreviewService = correctionPreviewService;
    }

    @GetMapping("/current-preview")
    public DocumentCorrectionPreviewResponse previewCurrent(@PathVariable Long documentId) {
        return correctionPreviewService.preview(documentId);
    }

    @GetMapping("/compare")
    public DocumentVersionComparisonResponse compare(
            @PathVariable Long documentId,
            @RequestParam Long oldVersionId,
            @RequestParam Long newVersionId
    ) {
        return comparisonService.compare(documentId, oldVersionId, newVersionId);
    }


    @GetMapping
    public List<DocumentVersionResponse> getVersions(
            @PathVariable Long documentId
    ) {

        return documentVersionService
                .getVersions(
                        documentId
                );
    }


    @PostMapping(
            consumes =
                    MediaType.MULTIPART_FORM_DATA_VALUE
    )
    @ResponseStatus(HttpStatus.CREATED)
    public DocumentVersionResponse uploadNewVersion(
            @PathVariable Long documentId,

            @RequestPart("file")
            MultipartFile file,

            @RequestParam(
                    value = "changeNote",
                    required = false
            )
            String changeNote
    ) {

        return documentVersionService
                .uploadNewVersion(
                        documentId,
                        file,
                        changeNote
                );
    }


    @GetMapping("/{versionId}/file")
    public ResponseEntity<Resource> getVersionFile(
            @PathVariable Long documentId,
            @PathVariable Long versionId
    ) {

        DocumentVersionService.VersionFile file =
                documentVersionService
                        .getVersionFile(
                                documentId,
                                versionId
                        );

        MediaType mediaType =
                MediaType.APPLICATION_PDF;

        if (
                file.mimeType() != null
                        &&
                !file.mimeType().isBlank()
        ) {

            try {

                mediaType =
                        MediaType.parseMediaType(
                                file.mimeType()
                        );

            } catch (
                    IllegalArgumentException ignored
            ) {
            }
        }

        ContentDisposition disposition =
                ContentDisposition
                        .inline()
                        .filename(
                                file.originalName(),
                                StandardCharsets.UTF_8
                        )
                        .build();

        return ResponseEntity
                .ok()
                .contentType(
                        mediaType
                )
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        disposition.toString()
                )
                .body(
                        file.resource()
                );
    }
}
