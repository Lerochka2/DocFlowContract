package by.bsuir.docflow.docflow_backend.documents.service;

import by.bsuir.docflow.docflow_backend.client.AiClient;
import by.bsuir.docflow.docflow_backend.documents.dto.DocumentPageIndexResponse;
import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.StoredFile;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import by.bsuir.docflow.docflow_backend.exception.DocumentNotFoundException;
import by.bsuir.docflow.docflow_backend.intelligence.dto.AiAnalyzeResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Path;
import java.util.List;

/** отдельно восстанавливает постраничный индекс старого PDF без изменения его решения AI. */
@Service
public class DocumentPageReindexService {
    private final DocumentRepository documents;
    private final AiClient aiClient;
    private final DocumentPageIndexWriter writer;

    public DocumentPageReindexService(DocumentRepository documents, AiClient aiClient,
                                      DocumentPageIndexWriter writer) {
        this.documents = documents;
        this.aiClient = aiClient;
        this.writer = writer;
    }

    public DocumentPageIndexResponse reindex(Long documentId) {
        requireAdmin();
        Document document = documents.findWithFileById(documentId)
                .orElseThrow(() -> new DocumentNotFoundException("Документ с ID " + documentId + " не найден"));
        StoredFile file = document.getFile();
        if (file == null || file.getId() == null || file.getStoragePath() == null
                || !"application/pdf".equalsIgnoreCase(file.getMimeType())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "У документа нет текущего PDF");
        }
        Long sourceFileId = file.getId();
        AiAnalyzeResponse extraction;
        try {
            extraction = aiClient.analyze(Path.of(file.getStoragePath()));
        } catch (RuntimeException error) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Не удалось извлечь страницы PDF для переиндексации", error);
        }
        List<String> pageTexts = extraction == null ? null : extraction.getPageTexts();
        if (pageTexts == null || (extraction.getPageCount() != null
                && pageTexts.size() != extraction.getPageCount())) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "AI-сервис не вернул надёжное разбиение текста по страницам");
        }
        int count = writer.saveIfCurrent(documentId, sourceFileId, pageTexts);
        return new DocumentPageIndexResponse(documentId, sourceFileId, count,
                Boolean.TRUE.equals(extraction.getRequiresOcr()));
    }

    private void requireAdmin() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || authentication.getAuthorities().stream()
                .noneMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Переиндексация доступна только администратору");
        }
    }
}
