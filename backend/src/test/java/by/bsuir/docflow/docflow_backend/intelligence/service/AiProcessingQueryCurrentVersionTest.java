package by.bsuir.docflow.docflow_backend.intelligence.service;

import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.StoredFile;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import by.bsuir.docflow.docflow_backend.documents.service.DocumentAccessService;
import by.bsuir.docflow.docflow_backend.intelligence.repository.AiProcessingResultRepository;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class AiProcessingQueryCurrentVersionTest {
    @Test
    void latestResultDoesNotFallBackToAnOlderFile() {
        AiProcessingResultRepository results = mock(AiProcessingResultRepository.class);
        DocumentRepository documents = mock(DocumentRepository.class);
        DocumentAccessService access = mock(DocumentAccessService.class);
        Document document = mock(Document.class);
        StoredFile file = mock(StoredFile.class);
        when(document.getFile()).thenReturn(file);
        when(file.getId()).thenReturn(12L);
        when(documents.findById(42L)).thenReturn(Optional.of(document));
        AiProcessingQueryService service = new AiProcessingQueryService(results, access, documents);

        assertThrows(ResponseStatusException.class, () -> service.getLatest(42L));

        verify(results).findFirstByDocumentIdAndSourceFileIdOrderByCreatedAtDescIdDesc(42L, 12L);
        verify(results, never()).findFirstByDocumentIdOrderByCreatedAtDesc(42L);
    }
}
