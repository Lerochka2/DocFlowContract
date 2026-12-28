package by.bsuir.docflow.docflow_backend.documents.service;

import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.DocumentPageText;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentPageTextRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/** сохраняет текст страниц PDF и не выдаёт страницы прежней версии файла. */
@Service
public class DocumentPageTextService {
    private static final int SEARCH_CHUNK_SIZE = 100;
    private final DocumentPageTextRepository repository;

    public DocumentPageTextService(DocumentPageTextRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public void replacePages(Document document, List<String> pageTexts) {
        Long fileId = currentFileId(document);
        repository.deleteByDocumentIdAndSourceFileId(document.getId(), fileId);
        if (pageTexts == null || pageTexts.isEmpty()) return;

        List<DocumentPageText> pages = new ArrayList<>();
        for (int index = 0; index < pageTexts.size(); index++) {
            String text = pageTexts.get(index);
            if (text == null || text.isBlank()) continue;
            DocumentPageText page = new DocumentPageText();
            page.setDocument(document);
            page.setSourceFileId(fileId);
            page.setPageNumber(index + 1);
            page.setText(text);
            pages.add(page);
        }
        if (!pages.isEmpty()) repository.saveAll(pages);
    }

    @Transactional(readOnly = true)
    public List<DocumentPageText> listCurrentPages(Document document) {
        Long fileId = currentFileId(document);
        return repository.findByDocumentIdAndSourceFileIdOrderByPageNumber(
                document.getId(), fileId);
    }

    @Transactional(readOnly = true)
    public List<DocumentPageText> findFirstMatchesForCurrentFiles(List<Long> accessibleDocumentIds,
                                                                   String normalizedQuery) {
        if (accessibleDocumentIds == null || accessibleDocumentIds.isEmpty()
                || normalizedQuery == null || normalizedQuery.isBlank()) return List.of();
        List<DocumentPageText> matches = new ArrayList<>();
        for (int start = 0; start < accessibleDocumentIds.size(); start += SEARCH_CHUNK_SIZE) {
            int end = Math.min(start + SEARCH_CHUNK_SIZE, accessibleDocumentIds.size());
            matches.addAll(repository.findFirstMatchesForCurrentFiles(
                    accessibleDocumentIds.subList(start, end), normalizedQuery));
        }
        return matches;
    }

    private Long currentFileId(Document document) {
        if (document == null || document.getId() == null || document.getFile() == null
                || document.getFile().getId() == null) {
            throw new IllegalArgumentException("Нужен сохранённый документ с текущим PDF-файлом");
        }
        return document.getFile().getId();
    }
}
