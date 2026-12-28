package by.bsuir.docflow.docflow_backend.documents.service;

import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.DocumentPageText;
import by.bsuir.docflow.docflow_backend.documents.model.StoredFile;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class DocumentWorkspaceContentSearchTest {
    @Test
    void findsCyrillicTermInsideCurrentPdfAndReturnsPageExcerpt() {
        var documents = mock(DocumentRepository.class);
        var access = mock(DocumentAccessService.class);
        var expiration = new ContractExpirationService();
        var pages = mock(DocumentPageTextService.class);
        var document = document(42L, 8L, "contract.pdf");
        when(documents.findAll()).thenReturn(List.of(document));
        when(access.filterAccessibleDocuments(anyList())).thenReturn(List.of(document));
        when(pages.findFirstMatchesForCurrentFiles(List.of(42L), "поставка"))
                .thenReturn(List.of(page(document, 8L, 3, "Обязательство: поставка оборудования до 31 декабря.")));

        var result = new DocumentWorkspaceService(documents, access, expiration, pages)
                .search("ПОСТАВКА", null, null, null);

        assertEquals(1, result.size());
        assertEquals(3, result.getFirst().matchPageNumber());
        assertTrue(result.getFirst().matchExcerpt().contains("поставка оборудования"));
    }

    @Test
    void sendsOnlyAccessibleDocumentIdsToContentSearch() {
        var documents = mock(DocumentRepository.class);
        var access = mock(DocumentAccessService.class);
        var expiration = new ContractExpirationService();
        var pages = mock(DocumentPageTextService.class);
        var visible = document(42L, 8L, "visible.pdf");
        var hidden = document(43L, 9L, "hidden.pdf");
        when(documents.findAll()).thenReturn(List.of(visible, hidden));
        when(access.filterAccessibleDocuments(anyList())).thenReturn(List.of(visible));

        var result = new DocumentWorkspaceService(documents, access, expiration, pages)
                .search("секретный", null, null, null);

        assertTrue(result.isEmpty());
        verify(pages).findFirstMatchesForCurrentFiles(List.of(42L), "секретный");
        verify(pages, never()).findFirstMatchesForCurrentFiles(argThat(ids -> ids.contains(43L)), anyString());
    }

    @Test
    void ignoresStalePageFromPreviousPdfVersion() {
        var documents = mock(DocumentRepository.class);
        var access = mock(DocumentAccessService.class);
        var pages = mock(DocumentPageTextService.class);
        var document = document(42L, 8L, "contract.pdf");
        when(documents.findAll()).thenReturn(List.of(document));
        when(access.filterAccessibleDocuments(anyList())).thenReturn(List.of(document));
        when(pages.findFirstMatchesForCurrentFiles(List.of(42L), "автоматизированного"))
                .thenReturn(List.of(page(document, 7L, 2, "Условия автоматизированного продления")));

        var result = new DocumentWorkspaceService(documents, access,
                new ContractExpirationService(), pages)
                .search("АВТОМАТИЗИРОВАННОГО", null, null, null);

        assertTrue(result.isEmpty());
    }

    @Test
    void returnsMetadataMatchWithoutPdfTextAndSkipsContentLookupForEmptyQuery() {
        var documents = mock(DocumentRepository.class);
        var access = mock(DocumentAccessService.class);
        var expiration = new ContractExpirationService();
        var pages = mock(DocumentPageTextService.class);
        var document = document(42L, 8L, "Договор поставки.pdf");
        when(documents.findAll()).thenReturn(List.of(document));
        when(access.filterAccessibleDocuments(anyList())).thenReturn(List.of(document));

        var service = new DocumentWorkspaceService(documents, access, expiration, pages);
        assertEquals(1, service.search("поставки", null, null, null).size());
        assertNull(service.search("поставки", null, null, null).getFirst().matchPageNumber());
        assertEquals(1, service.search("", null, null, null).size());
        verify(pages, never()).findFirstMatchesForCurrentFiles(anyList(), eq(""));
    }

    private Document document(Long id, Long fileId, String name) {
        var document = new Document();
        ReflectionTestUtils.setField(document, "id", id);
        var file = new StoredFile();
        ReflectionTestUtils.setField(file, "id", fileId);
        file.setOriginalName(name);
        document.setFile(file);
        return document;
    }

    private DocumentPageText page(Document document, Long fileId, int number, String text) {
        var page = new DocumentPageText();
        page.setDocument(document);
        page.setSourceFileId(fileId);
        page.setPageNumber(number);
        page.setText(text);
        return page;
    }
}
