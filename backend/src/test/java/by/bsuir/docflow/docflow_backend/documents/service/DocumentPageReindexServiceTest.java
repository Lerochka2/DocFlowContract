package by.bsuir.docflow.docflow_backend.documents.service;

import by.bsuir.docflow.docflow_backend.client.AiClient;
import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.StoredFile;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentStatus;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import by.bsuir.docflow.docflow_backend.intelligence.dto.AiAnalyzeResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class DocumentPageReindexServiceTest {
    @AfterEach void clearSecurity() { SecurityContextHolder.clearContext(); }

    @Test
    void rejectsNonAdminBeforeReadingPdf() {
        authenticate("ROLE_DOCUMENT_OPERATOR");
        var documents = mock(DocumentRepository.class);
        var client = mock(AiClient.class);
        var writer = mock(DocumentPageIndexWriter.class);

        var error = assertThrows(ResponseStatusException.class,
                () -> new DocumentPageReindexService(documents, client, writer).reindex(42L));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
        verifyNoInteractions(documents, client, writer);
    }

    @Test
    void reindexesLegacyPdfWithoutChangingClassificationOrStatus() {
        authenticate("ROLE_ADMIN");
        var documents = mock(DocumentRepository.class);
        var client = mock(AiClient.class);
        var writer = mock(DocumentPageIndexWriter.class);
        var document = document(42L, 8L);
        when(documents.findWithFileById(42L)).thenReturn(Optional.of(document));
        var response = new AiAnalyzeResponse();
        response.setPageTexts(List.of("первая", "", "третья"));
        response.setPageCount(3);
        response.setRequiresOcr(true);
        when(client.analyze(Path.of("contract.pdf"))).thenReturn(response);
        when(writer.saveIfCurrent(42L, 8L, response.getPageTexts())).thenReturn(2);

        var result = new DocumentPageReindexService(documents, client, writer).reindex(42L);

        assertEquals(2, result.indexedPages());
        assertEquals(8L, result.sourceFileId());
        assertTrue(result.requiresOcr());
        assertEquals(DocumentStatus.VERIFIED, document.getStatus());
        verify(documents, never()).save(any());
    }

    @Test
    void refusesAiResponseWithoutPageBoundaries() {
        authenticate("ROLE_ADMIN");
        var documents = mock(DocumentRepository.class);
        var client = mock(AiClient.class);
        var writer = mock(DocumentPageIndexWriter.class);
        when(documents.findWithFileById(42L)).thenReturn(Optional.of(document(42L, 8L)));
        when(client.analyze(any(Path.class))).thenReturn(new AiAnalyzeResponse());

        var error = assertThrows(ResponseStatusException.class,
                () -> new DocumentPageReindexService(documents, client, writer).reindex(42L));

        assertEquals(HttpStatus.BAD_GATEWAY, error.getStatusCode());
        verifyNoInteractions(writer);
    }

    private void authenticate(String role) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("tester", "token",
                        List.of(new SimpleGrantedAuthority(role))));
    }

    static Document document(Long documentId, Long fileId) {
        var document = new Document();
        ReflectionTestUtils.setField(document, "id", documentId);
        document.setStatus(DocumentStatus.VERIFIED);
        var file = new StoredFile();
        ReflectionTestUtils.setField(file, "id", fileId);
        file.setMimeType("application/pdf");
        file.setStoragePath("contract.pdf");
        document.setFile(file);
        return document;
    }
}
