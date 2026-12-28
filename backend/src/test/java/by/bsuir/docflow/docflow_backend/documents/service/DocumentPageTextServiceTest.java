package by.bsuir.docflow.docflow_backend.documents.service;

import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.DocumentPageText;
import by.bsuir.docflow.docflow_backend.documents.model.StoredFile;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentPageTextRepository;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

class DocumentPageTextServiceTest {
    @Test
    void replacesOnlyCurrentFilePagesAndKeepsOriginalPageNumbers() {
        var repository = mock(DocumentPageTextRepository.class);
        var document = document(42L, 7L);
        var service = new DocumentPageTextService(repository);

        service.replacePages(document, List.of("первая", "  ", "третья"));

        verify(repository).deleteByDocumentIdAndSourceFileId(42L, 7L);
        @SuppressWarnings("unchecked")
        var pages = (List<DocumentPageText>) mockingDetails(repository).getInvocations().stream()
                .filter(invocation -> invocation.getMethod().getName().equals("saveAll"))
                .findFirst().orElseThrow().getArgument(0);
        assertEquals(List.of(1, 3), pages.stream().map(DocumentPageText::getPageNumber).toList());
        assertEquals(List.of("первая", "третья"), pages.stream().map(DocumentPageText::getText).toList());
        assertEquals(List.of(7L, 7L), pages.stream().map(DocumentPageText::getSourceFileId).toList());
    }

    @Test
    void readsOnlyPagesOfCurrentFileAfterReplacement() {
        var repository = mock(DocumentPageTextRepository.class);
        var document = document(42L, 8L);
        var service = new DocumentPageTextService(repository);

        service.listCurrentPages(document);

        verify(repository).findByDocumentIdAndSourceFileIdOrderByPageNumber(42L, 8L);
        verify(repository, never()).findByDocumentIdAndSourceFileIdOrderByPageNumber(42L, 7L);
    }

    @Test
    void emptyOcrOutputClearsCurrentFilePages() {
        var repository = mock(DocumentPageTextRepository.class);
        var service = new DocumentPageTextService(repository);

        service.replacePages(document(42L, 8L), null);

        verify(repository).deleteByDocumentIdAndSourceFileId(42L, 8L);
        verify(repository, never()).saveAll(anyList());
    }

    private Document document(Long documentId, Long fileId) {
        var document = new Document();
        ReflectionTestUtils.setField(document, "id", documentId);
        var file = new StoredFile();
        ReflectionTestUtils.setField(file, "id", fileId);
        document.setFile(file);
        return document;
    }
}
