package by.bsuir.docflow.docflow_backend.intelligence.service;

import by.bsuir.docflow.docflow_backend.documents.service.DocumentAuditService;
import by.bsuir.docflow.docflow_backend.documents.service.DocumentMetadataExtractionService;
import by.bsuir.docflow.docflow_backend.documents.service.DocumentPageTextService;
import by.bsuir.docflow.docflow_backend.intelligence.service.AiProcessingService;
import by.bsuir.docflow.docflow_backend.workflow.service.DocumentRoutingService;
import by.bsuir.docflow.docflow_backend.client.AiClient;
import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.StoredFile;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentAuditEventType;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentStatus;
import by.bsuir.docflow.docflow_backend.intelligence.repository.AiProcessingResultRepository;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** проверяет сохранение ошибки обработки при недоступном AI-сервисе. */
class AiProcessingFailureTest {
    @Test
    void failedAiCallMarksDocumentForRetry() throws Exception {
        DocumentRepository documents = mock(DocumentRepository.class);
        AiProcessingResultRepository results = mock(AiProcessingResultRepository.class);
        AiClient client = mock(AiClient.class);
        DocumentAuditService audit = mock(DocumentAuditService.class);
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        AiProcessingService service = new AiProcessingService(documents, results, client,
                mock(DocumentRoutingService.class), mock(DocumentMetadataExtractionService.class),
                audit, mock(DocumentPageTextService.class), transactions);
        Document document = new Document();
        ReflectionTestUtils.setField(document, "id", 63L);
        document.setStatus(DocumentStatus.UPLOADED);
        StoredFile file = new StoredFile();
        file.setOriginalName("contract.pdf");
        file.setMimeType("application/pdf");
        file.setStoragePath("contract.pdf");
        document.setFile(file);
        when(documents.findById(63L)).thenReturn(Optional.of(document));
        when(client.analyze(any(Path.class))).thenThrow(new IllegalStateException("AI offline"));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.analyze(63L));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatusCode());
        assertEquals(DocumentStatus.PROCESSING_FAILED, document.getStatus());
        verify(documents).save(document);
        verify(audit).recordSystemEvent(eq(document), eq(DocumentAuditEventType.AI_ANALYSIS_FAILED),
                any(), any());
        verifyNoInteractions(results);
    }
}
