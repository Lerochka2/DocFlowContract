package by.bsuir.docflow.docflow_backend.intelligence.service;

import by.bsuir.docflow.docflow_backend.documents.service.DocumentAuditService;
import by.bsuir.docflow.docflow_backend.documents.service.DocumentMetadataExtractionService;
import by.bsuir.docflow.docflow_backend.intelligence.service.AiProcessingService;
import by.bsuir.docflow.docflow_backend.workflow.service.DocumentRoutingService;
import by.bsuir.docflow.docflow_backend.client.AiClient;
import by.bsuir.docflow.docflow_backend.intelligence.dto.AiAnalyzeResponse;
import by.bsuir.docflow.docflow_backend.intelligence.model.AiProcessingResult;
import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.StoredFile;
import by.bsuir.docflow.docflow_backend.documents.service.DocumentPageTextService;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentStatus;
import by.bsuir.docflow.docflow_backend.intelligence.repository.AiProcessingResultRepository;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** проверяет сохранение и выдачу результата OCR. */
class AiOcrResultTest {
    @ParameterizedTest
    @ValueSource(strings = {"0.99", "null"})
    void unsupportedPredictionNeverStartsAutomaticWorkflow(String confidence) throws Exception {
        var documents = mock(DocumentRepository.class);
        var results = mock(AiProcessingResultRepository.class);
        var client = mock(AiClient.class);
        var routing = mock(DocumentRoutingService.class);
        var transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        var service = new AiProcessingService(documents, results, client, routing,
                mock(DocumentMetadataExtractionService.class), mock(DocumentAuditService.class),
                mock(DocumentPageTextService.class), transactions);
        var document = new Document();
        ReflectionTestUtils.setField(document, "id", 11L);
        document.setStatus(DocumentStatus.UPLOADED);
        var file = new StoredFile();
        file.setMimeType("application/pdf");
        file.setStoragePath("unsupported.pdf");
        document.setFile(file);
        when(documents.findById(11L)).thenReturn(Optional.of(document));
        var response = JsonMapper.builder().build().readValue(
                "{\"text\":\"СЧЁТ НА ОПЛАТУ\",\"pageTexts\":[\"СЧЁТ НА ОПЛАТУ\"],"
                + "\"predictedType\":\"OTHER\",\"documentType\":\"OTHER\","
                + "\"classificationAccepted\":true,\"reviewRequired\":false,\"confidence\":"
                + confidence + "}",
                AiAnalyzeResponse.class);
        when(client.analyze(any(Path.class))).thenReturn(response);
        when(results.save(any(AiProcessingResult.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var answer = service.analyze(11L);

        assertEquals(DocumentStatus.REVIEW_REQUIRED, document.getStatus());
        assertNull(document.getDocumentType());
        assertFalse(answer.getClassificationAccepted());
        assertTrue(answer.getReviewRequired());
        if ("null".equals(confidence)) {
            assertNull(answer.getConfidence());
        }
        verifyNoInteractions(routing);
    }

    @ParameterizedTest
    @CsvSource({"true,false,SUCCESS", "true,true,OCR_REQUIRED", "false,false,SUCCESS", "null,false,SUCCESS"})
    void savesOcrMetadataAndKeepsManualReview(String used, boolean requires, String status) throws Exception {
        var documents = mock(DocumentRepository.class);
        var results = mock(AiProcessingResultRepository.class);
        var client = mock(AiClient.class);
        var pageTexts = mock(DocumentPageTextService.class);
        var transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        var service = new AiProcessingService(documents, results, client,
                mock(DocumentRoutingService.class), mock(DocumentMetadataExtractionService.class),
                mock(DocumentAuditService.class), pageTexts, transactions);
        var document = new Document();
        ReflectionTestUtils.setField(document, "id", 10L);
        document.setStatus(DocumentStatus.UPLOADED);
        var file = new StoredFile();
        file.setMimeType("application/pdf");
        file.setStoragePath("synthetic-scan.pdf");
        document.setFile(file);
        when(documents.findById(10L)).thenReturn(Optional.of(document));
        // Deserialize the Python API contract, including compatibility with old responses.
        var response = JsonMapper.builder().build().readValue(
                "{\"ocrUsed\":" + used + ",\"requiresOcr\":" + requires
                + ",\"text\":\"ДОГОВОР ПОСТАВКИ\",\"pageTexts\":[\"ДОГОВОР\",\"ПОСТАВКИ\"],\"reviewRequired\":true,"
                + "\"classificationAccepted\":false,\"predictedType\":\"CONTRACT\","
                + "\"explanation\":{\"method\":\"tfidf_logreg_margin\",\"supporting\":[]}}",
                AiAnalyzeResponse.class);
        when(client.analyze(any(Path.class))).thenReturn(response);
        when(results.save(any(AiProcessingResult.class))).thenAnswer(invocation -> {
            AiProcessingResult saved = invocation.getArgument(0);
            assertEquals(Boolean.valueOf(used), saved.getOcrUsed());
            assertEquals("ДОГОВОР ПОСТАВКИ", saved.getRecognizedText());
            assertEquals(status, saved.getProcessingStatus().name());
            assertTrue(saved.getExplanation().contains("tfidf_logreg_margin"));
            return saved;
        });
        service.analyze(10L);
        assertEquals(DocumentStatus.REVIEW_REQUIRED, document.getStatus());
        verify(results).save(any(AiProcessingResult.class));
        verify(pageTexts).replacePages(document, java.util.List.of("ДОГОВОР", "ПОСТАВКИ"));
    }
}
