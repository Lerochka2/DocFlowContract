package by.bsuir.docflow.docflow_backend.intelligence.service;

import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.StoredFile;
import by.bsuir.docflow.docflow_backend.intelligence.model.AiProcessingResult;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import by.bsuir.docflow.docflow_backend.documents.service.DocumentAccessService;
import by.bsuir.docflow.docflow_backend.intelligence.repository.AiProcessingResultRepository;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class AiProcessingQueryCurrentVersionTest {
    @Test
    void historyKeepsOldResultsButHidesExplanationsForPreviousFiles() {
        AiProcessingResultRepository results = mock(AiProcessingResultRepository.class);
        DocumentRepository documents = mock(DocumentRepository.class);
        DocumentAccessService access = mock(DocumentAccessService.class);
        Document document = mock(Document.class);
        StoredFile file = mock(StoredFile.class);
        AiProcessingResult current = mock(AiProcessingResult.class);
        AiProcessingResult previous = mock(AiProcessingResult.class);
        when(document.getFile()).thenReturn(file);
        when(file.getId()).thenReturn(12L);
        when(documents.findById(42L)).thenReturn(Optional.of(document));
        when(results.findByDocumentIdOrderByCreatedAtDesc(42L)).thenReturn(List.of(current, previous));
        when(current.getDocument()).thenReturn(document);
        when(previous.getDocument()).thenReturn(document);
        when(current.getSourceFileId()).thenReturn(12L);
        when(previous.getSourceFileId()).thenReturn(11L);
        when(current.getExplanation()).thenReturn("{\"current\":true}");
        when(previous.getExplanation()).thenReturn("{\"previous\":true}");
        AiProcessingQueryService service = new AiProcessingQueryService(results, access, documents);

        var history = service.getHistory(42L);

        assertEquals(2, history.size());
        assertEquals("{\"current\":true}", history.get(0).explanation());
        assertNull(history.get(1).explanation());
    }

    @Test
    void latestResultIncludesPersistedModelEvidenceForCurrentFile() {
        AiProcessingResultRepository results = mock(AiProcessingResultRepository.class);
        DocumentRepository documents = mock(DocumentRepository.class);
        DocumentAccessService access = mock(DocumentAccessService.class);
        Document document = mock(Document.class);
        StoredFile file = mock(StoredFile.class);
        AiProcessingResult result = mock(AiProcessingResult.class);
        when(document.getFile()).thenReturn(file);
        when(file.getId()).thenReturn(12L);
        when(documents.findById(42L)).thenReturn(Optional.of(document));
        when(results.findFirstByDocumentIdAndSourceFileIdOrderByCreatedAtDescIdDesc(42L, 12L))
                .thenReturn(Optional.of(result));
        when(result.getDocument()).thenReturn(document);
        when(result.getExplanation()).thenReturn("{\"method\":\"tfidf_logreg_margin\"}");
        AiProcessingQueryService service = new AiProcessingQueryService(results, access, documents);

        assertEquals("{\"method\":\"tfidf_logreg_margin\"}", service.getLatest(42L).explanation());
    }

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
