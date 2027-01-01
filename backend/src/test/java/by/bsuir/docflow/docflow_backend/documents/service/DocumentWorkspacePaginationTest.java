package by.bsuir.docflow.docflow_backend.documents.service;

import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.DocumentPageText;
import by.bsuir.docflow.docflow_backend.documents.model.StoredFile;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import by.bsuir.docflow.docflow_backend.workflow.model.enums.RoutingTarget;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class DocumentWorkspacePaginationTest {
    @AfterEach
    void clearSecurity() { SecurityContextHolder.clearContext(); }

    @Test
    void returnsOnlyRequestedPageAndItsTotalWithCurrentPdfExcerpt() {
        var documents = mock(DocumentRepository.class);
        var access = mock(DocumentAccessService.class);
        var pages = mock(DocumentPageTextService.class);
        var document = document(42L, 8L);
        var secondDocument = document(43L, 9L);
        authenticate("ROLE_LAWYER");
        when(documents.searchWorkspace(eq(false), eq(RoutingTarget.LAWYER), isNull(), isNull(),
                isNull(), eq("поставка"), eq(true), any(), any(), any(Pageable.class)))
                .thenAnswer(invocation -> new PageImpl<>(List.of(document, secondDocument), invocation.getArgument(9), 52));
        when(pages.findFirstMatchesForCurrentFiles(List.of(42L, 43L), "поставка"))
                .thenReturn(List.of(page(document, 8L, "Поставка оборудования")));

        var result = new DocumentWorkspaceService(documents, access, new ContractExpirationService(), pages)
                .search("ПОСТАВКА", null, null, null, 2, 25);

        assertEquals(2, result.page());
        assertEquals(25, result.size());
        assertEquals(52, result.total());
        assertEquals(42L, result.items().getFirst().documentId());
        assertEquals(1, result.items().getFirst().matchPageNumber());
        verify(documents, never()).findAll();
    }

    @Test
    void ignoresStalePdfPageAndRejectsOversizedPage() {
        var documents = mock(DocumentRepository.class);
        var access = mock(DocumentAccessService.class);
        var pages = mock(DocumentPageTextService.class);
        var document = document(42L, 8L);
        authenticate("ROLE_ADMIN");
        when(documents.searchWorkspace(anyBoolean(), isNull(), isNull(), isNull(), isNull(),
                eq("поставка"), eq(true), any(), any(), any(Pageable.class)))
                .thenAnswer(invocation -> new PageImpl<>(List.of(document), invocation.getArgument(9), 1));
        when(pages.findFirstMatchesForCurrentFiles(List.of(42L), "поставка"))
                .thenReturn(List.of(page(document, 7L, "Поставка оборудования")));
        var service = new DocumentWorkspaceService(documents, access, new ContractExpirationService(), pages);

        assertNull(service.search("поставка", null, null, null, 0, 25)
                .items().getFirst().matchPageNumber());
        assertThrows(ResponseStatusException.class,
                () -> service.search("", null, null, null, 0, 101));
    }

    private Document document(long id, long fileId) {
        var document = new Document();
        ReflectionTestUtils.setField(document, "id", id);
        var file = new StoredFile();
        ReflectionTestUtils.setField(file, "id", fileId);
        file.setOriginalName("contract.pdf");
        document.setFile(file);
        return document;
    }

    private void authenticate(String authority) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "test", "unused", List.of(new SimpleGrantedAuthority(authority))));
    }

    private DocumentPageText page(Document document, long fileId, String text) {
        var page = new DocumentPageText();
        page.setDocument(document);
        page.setSourceFileId(fileId);
        page.setPageNumber(1);
        page.setText(text);
        return page;
    }
}
