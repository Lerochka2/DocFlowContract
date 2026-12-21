package by.bsuir.docflow.docflow_backend.documents.service;

import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.StoredFile;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentLinkRepository;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import by.bsuir.docflow.docflow_backend.intelligence.model.AiProcessingResult;
import by.bsuir.docflow.docflow_backend.intelligence.repository.AiProcessingResultRepository;
import by.bsuir.docflow.docflow_backend.sed.repository.SedDispatchRepository;
import by.bsuir.docflow.docflow_backend.workflow.repository.DocumentRouteRepository;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DocumentSummaryCurrentAiTest {
    private final DocumentRepository documents = mock(DocumentRepository.class);
    private final AiProcessingResultRepository aiResults = mock(AiProcessingResultRepository.class);
    private final DocumentRouteRepository routes = mock(DocumentRouteRepository.class);
    private final DocumentLinkRepository links = mock(DocumentLinkRepository.class);
    private final SedDispatchRepository dispatches = mock(SedDispatchRepository.class);
    private final DocumentAccessService access = mock(DocumentAccessService.class);
    private final ContractExpirationService expiration = mock(ContractExpirationService.class);
    private final DocumentSummaryService service = new DocumentSummaryService(
            documents, aiResults, routes, links, dispatches, access, expiration);

    @Test
    void hidesPredictionFromOldPdfAfterNewVersionWasUploaded() {
        arrange(false);

        assertNull(service.getSummary(42L).ai());
        verify(aiResults).findFirstByDocumentIdAndSourceFileIdOrderByCreatedAtDescIdDesc(42L, 12L);
    }

    @Test
    void showsPredictionRecordedForCurrentVersion() {
        arrange(true);

        assertNotNull(service.getSummary(42L).ai());
    }

    private void arrange(boolean currentAnalysisExists) {
        Document document = mock(Document.class);
        StoredFile file = mock(StoredFile.class);
        when(document.getId()).thenReturn(42L);
        when(document.getFile()).thenReturn(file);
        when(file.getId()).thenReturn(12L);
        when(documents.findById(42L)).thenReturn(Optional.of(document));
        AiProcessingResult ai = mock(AiProcessingResult.class);
        when(ai.getId()).thenReturn(7L);
        when(ai.getDocument()).thenReturn(document);
        when(aiResults.findFirstByDocumentIdAndSourceFileIdOrderByCreatedAtDescIdDesc(42L, 12L))
                .thenReturn(currentAnalysisExists ? Optional.of(ai) : Optional.empty());
        when(expiration.calculate(document)).thenReturn(new ContractExpirationService.ExpirationInfo(null, null));
    }
}
