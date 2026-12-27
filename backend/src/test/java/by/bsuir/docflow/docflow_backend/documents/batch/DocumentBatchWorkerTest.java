package by.bsuir.docflow.docflow_backend.documents.batch;

import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.StoredFile;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentStatus;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import by.bsuir.docflow.docflow_backend.intelligence.dto.AiProcessingResponse;
import by.bsuir.docflow.docflow_backend.intelligence.repository.AiProcessingResultRepository;
import by.bsuir.docflow.docflow_backend.intelligence.service.AiProcessingService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.mockito.Mockito.*;

class DocumentBatchWorkerTest {
    @Test
    void acceptedJobFinishesEvenWhenItsUploaderHasLeft() {
        DocumentBatchService batches = mock(DocumentBatchService.class);
        AiProcessingService analysis = mock(AiProcessingService.class);
        DocumentRepository documents = mock(DocumentRepository.class);
        AiProcessingResultRepository results = mock(AiProcessingResultRepository.class);
        var claim = new DocumentBatchService.Claim(7L, 42L, "lease-1", 1);
        when(batches.claimOne()).thenReturn(Optional.of(claim));
        Document document = new Document();
        StoredFile file = new StoredFile();
        ReflectionTestUtils.setField(file, "id", 9L);
        document.setFile(file);
        when(documents.findById(42L)).thenReturn(Optional.of(document));
        when(results.findFirstByDocumentIdAndSourceFileIdOrderByCreatedAtDescIdDesc(42L, 9L))
                .thenReturn(Optional.empty());
        AiProcessingResponse response = mock(AiProcessingResponse.class);
        when(response.getReviewRequired()).thenReturn(false);
        when(analysis.analyze(42L)).thenReturn(response);

        new DocumentBatchWorker(batches, analysis, documents, results).processNext();

        verify(batches).complete(claim, "READY", "Анализ завершён");
    }

    @Test
    void temporaryAiFailureIsReturnedToQueuePolicy() {
        DocumentBatchService batches = mock(DocumentBatchService.class);
        AiProcessingService analysis = mock(AiProcessingService.class);
        DocumentRepository documents = mock(DocumentRepository.class);
        AiProcessingResultRepository results = mock(AiProcessingResultRepository.class);
        var claim = new DocumentBatchService.Claim(7L, 42L, "lease-1", 1);
        when(batches.claimOne()).thenReturn(Optional.of(claim));
        Document document = new Document();
        StoredFile file = new StoredFile();
        ReflectionTestUtils.setField(file, "id", 9L);
        document.setFile(file);
        when(documents.findById(42L)).thenReturn(Optional.of(document));
        when(results.findFirstByDocumentIdAndSourceFileIdOrderByCreatedAtDescIdDesc(42L, 9L))
                .thenReturn(Optional.empty());
        when(analysis.analyze(42L)).thenThrow(new IllegalStateException("AI unavailable"));

        new DocumentBatchWorker(batches, analysis, documents, results).processNext();

        verify(batches).fail(eq(claim), any(RuntimeException.class));
    }

    @Test
    void staleLeaseResetsInterruptedDocumentBeforeRetry() {
        DocumentBatchService batches = mock(DocumentBatchService.class);
        AiProcessingService analysis = mock(AiProcessingService.class);
        DocumentRepository documents = mock(DocumentRepository.class);
        AiProcessingResultRepository results = mock(AiProcessingResultRepository.class);
        var claim = new DocumentBatchService.Claim(7L, 42L, "lease-2", 2);
        when(batches.claimOne()).thenReturn(Optional.of(claim));
        Document document = new Document();
        document.setStatus(DocumentStatus.AI_PROCESSING);
        StoredFile file = new StoredFile();
        ReflectionTestUtils.setField(file, "id", 9L);
        document.setFile(file);
        when(documents.findById(42L)).thenReturn(Optional.of(document));
        when(results.findFirstByDocumentIdAndSourceFileIdOrderByCreatedAtDescIdDesc(42L, 9L))
                .thenReturn(Optional.empty());
        when(analysis.analyze(42L)).thenReturn(mock(AiProcessingResponse.class));

        new DocumentBatchWorker(batches, analysis, documents, results).processNext();

        verify(documents).save(document);
        verify(analysis).analyze(42L);
    }
}
