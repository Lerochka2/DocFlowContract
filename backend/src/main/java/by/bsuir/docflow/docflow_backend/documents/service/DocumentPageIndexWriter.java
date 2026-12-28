package by.bsuir.docflow.docflow_backend.documents.service;

import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import by.bsuir.docflow.docflow_backend.exception.DocumentNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Objects;

/** сохраняет страницы только если во время извлечения PDF не заменили. */
@Service
public class DocumentPageIndexWriter {
    private final DocumentRepository documents;
    private final DocumentPageTextService pages;

    public DocumentPageIndexWriter(DocumentRepository documents, DocumentPageTextService pages) {
        this.documents = documents;
        this.pages = pages;
    }

    @Transactional
    public int saveIfCurrent(Long documentId, Long expectedFileId, List<String> pageTexts) {
        Document current = documents.findByIdForUpdate(documentId)
                .orElseThrow(() -> new DocumentNotFoundException("Документ с ID " + documentId + " не найден"));
        if (current.getFile() == null || !Objects.equals(current.getFile().getId(), expectedFileId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "PDF изменился во время извлечения текста; повторите переиндексацию");
        }
        pages.replacePages(current, pageTexts);
        return (int) pageTexts.stream().filter(text -> text != null && !text.isBlank()).count();
    }
}
