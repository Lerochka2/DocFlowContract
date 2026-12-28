package by.bsuir.docflow.docflow_backend.documents.service;

import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DocumentPageIndexWriterTest {
    @Test
    void refusesToSaveTextIfPdfChangedDuringExtraction() {
        var documents = mock(DocumentRepository.class);
        var pages = mock(DocumentPageTextService.class);
        when(documents.findByIdForUpdate(42L))
                .thenReturn(Optional.of(DocumentPageReindexServiceTest.document(42L, 9L)));

        var error = assertThrows(ResponseStatusException.class,
                () -> new DocumentPageIndexWriter(documents, pages)
                        .saveIfCurrent(42L, 8L, List.of("старый PDF")));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        verifyNoInteractions(pages);
    }

    @Test
    void usesReplaceOperationSoRepeatedReindexIsIdempotent() {
        var documents = mock(DocumentRepository.class);
        var pages = mock(DocumentPageTextService.class);
        var document = DocumentPageReindexServiceTest.document(42L, 8L);
        when(documents.findByIdForUpdate(42L)).thenReturn(Optional.of(document));
        var writer = new DocumentPageIndexWriter(documents, pages);

        assertEquals(1, writer.saveIfCurrent(42L, 8L, List.of("текст")));
        assertEquals(1, writer.saveIfCurrent(42L, 8L, List.of("текст")));

        verify(pages, times(2)).replacePages(document, List.of("текст"));
    }
}
