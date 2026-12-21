package by.bsuir.docflow.docflow_backend.documents.service;

import by.bsuir.docflow.docflow_backend.client.AiClient;
import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.StoredFile;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentStatus;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentType;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import by.bsuir.docflow.docflow_backend.intelligence.dto.AiAnalyzeResponse;
import by.bsuir.docflow.docflow_backend.intelligence.model.AiProcessingResult;
import by.bsuir.docflow.docflow_backend.intelligence.repository.AiProcessingResultRepository;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import org.mockito.ArgumentCaptor;
import static org.mockito.Mockito.*;

class DocumentCorrectionPreviewServiceTest {
    private final DocumentRepository documents = mock(DocumentRepository.class);
    private final DocumentAccessService access = mock(DocumentAccessService.class);
    private final AiClient ai = mock(AiClient.class);
    private final AiProcessingResultRepository results = mock(AiProcessingResultRepository.class);
    private final DocumentCorrectionPreviewService service = new DocumentCorrectionPreviewService(
            documents, access, ai, new DocumentMetadataExtractionService(), results);

    @Test
    void suggestsTypeAndNewAmountFromCurrentPdfWithoutChangingSavedDocument() {
        Document document = returnedDocument();
        when(documents.findById(42L)).thenReturn(Optional.of(document));
        AiAnalyzeResponse analysis = new AiAnalyzeResponse();
        analysis.setPredictedType("AMENDMENT_CHANGE");
        analysis.setConfidence(0.93);
        analysis.setOcrUsed(true);
        analysis.setText("Дополнительное соглашение № 2. Стороны согласовали изменить сумму до 150000 BYN.");
        when(ai.analyze(Path.of("new.pdf"))).thenReturn(analysis);

        var preview = service.preview(42L);

        assertEquals(12L, preview.fileId());
        assertEquals("AMENDMENT_CHANGE", preview.predictedType());
        assertTrue(preview.ocrUsed());
        assertTrue(preview.metadataSuggestions().stream().anyMatch(suggestion ->
                suggestion.field().equals("amount") && suggestion.newValue().equals("150000")));
        assertEquals(DocumentType.CONTRACT, document.getDocumentType());
        verify(documents, never()).save(any());
    }

    @Test
    void incompleteOcrCannotBePresentedAsReadyForConfirmation() {
        Document document = returnedDocument();
        when(documents.findById(42L)).thenReturn(Optional.of(document));
        AiAnalyzeResponse analysis = new AiAnalyzeResponse();
        analysis.setRequiresOcr(true);
        analysis.setText("Часть текста");
        when(ai.analyze(Path.of("new.pdf"))).thenReturn(analysis);

        var preview = service.previewAndRecord(42L);

        assertTrue(preview.requiresOcr());
        assertTrue(preview.metadataSuggestions().isEmpty());
        verify(results, never()).save(any());
    }

    @Test
    void recordsAiResultForNewFileOnlyWhenResubmitted() {
        Document document = returnedDocument();
        when(documents.findById(42L)).thenReturn(Optional.of(document));
        AiAnalyzeResponse analysis = new AiAnalyzeResponse();
        analysis.setPredictedType("CONTRACT");
        analysis.setConfidence(0.82);
        analysis.setOcrUsed(true);
        analysis.setText("Договор № 2. Стоимость составляет 50000 BYN.");
        when(ai.analyze(Path.of("new.pdf"))).thenReturn(analysis);

        service.previewAndRecord(42L);

        ArgumentCaptor<AiProcessingResult> captured = ArgumentCaptor.forClass(AiProcessingResult.class);
        verify(results).save(captured.capture());
        assertEquals(DocumentType.CONTRACT, captured.getValue().getPredictedType());
        assertEquals(12L, captured.getValue().getSourceFileId());
        assertEquals(analysis.getText(), captured.getValue().getRecognizedText());
        assertTrue(captured.getValue().getOcrUsed());
    }

    private Document returnedDocument() {
        Document document = mock(Document.class);
        StoredFile file = mock(StoredFile.class);
        when(file.getId()).thenReturn(12L);
        when(file.getStoragePath()).thenReturn("new.pdf");
        when(document.getFile()).thenReturn(file);
        when(document.getStatus()).thenReturn(DocumentStatus.RETURNED_FOR_CORRECTION);
        when(document.getDocumentType()).thenReturn(DocumentType.CONTRACT);
        return document;
    }
}
