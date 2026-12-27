package by.bsuir.docflow.docflow_backend.workflow.service;

import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.StoredFile;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentStatus;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentType;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import by.bsuir.docflow.docflow_backend.documents.service.DocumentAuditService;
import by.bsuir.docflow.docflow_backend.documents.service.DocumentMetadataExtractionService;
import by.bsuir.docflow.docflow_backend.intelligence.model.AiProcessingResult;
import by.bsuir.docflow.docflow_backend.intelligence.repository.AiProcessingResultRepository;
import by.bsuir.docflow.docflow_backend.workflow.dto.ManualReviewRequest;
import by.bsuir.docflow.docflow_backend.workflow.model.ClassificationFeedback;
import by.bsuir.docflow.docflow_backend.workflow.repository.ClassificationFeedbackRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ClassificationFeedbackTest {
    @Test
    void correctionIsSavedWithCurrentAiResultAndReviewer() {
        DocumentRepository documents = mock(DocumentRepository.class);
        AiProcessingResultRepository results = mock(AiProcessingResultRepository.class);
        ClassificationFeedbackRepository feedback = mock(ClassificationFeedbackRepository.class);
        Document document = new Document();
        ReflectionTestUtils.setField(document, "id", 42L);
        document.setStatus(DocumentStatus.REVIEW_REQUIRED);
        StoredFile file = new StoredFile();
        ReflectionTestUtils.setField(file, "id", 12L);
        document.setFile(file);
        AiProcessingResult result = new AiProcessingResult();
        ReflectionTestUtils.setField(result, "id", 91L);
        result.setPredictedType(DocumentType.CONTRACT);
        result.setConfidence(new BigDecimal("0.52000"));
        result.setModelVersion("tfidf-logreg-v4");
        when(documents.findById(42L)).thenReturn(Optional.of(document));
        when(results.findFirstByDocumentIdAndSourceFileIdOrderByCreatedAtDescIdDesc(42L, 12L))
                .thenReturn(Optional.of(result));
        DocumentReviewService service = new DocumentReviewService(
                documents, mock(DocumentRoutingService.class), results,
                mock(DocumentMetadataExtractionService.class), mock(DocumentAuditService.class), feedback);

        service.review(42L, new ManualReviewRequest(DocumentType.APPENDIX), 7L);

        ArgumentCaptor<ClassificationFeedback> saved = ArgumentCaptor.forClass(ClassificationFeedback.class);
        verify(feedback).save(saved.capture());
        assertEquals(42L, saved.getValue().getDocumentId());
        assertEquals(12L, saved.getValue().getSourceFileId());
        assertEquals(91L, saved.getValue().getAiResultId());
        assertEquals(DocumentType.CONTRACT, saved.getValue().getPredictedType());
        assertEquals(DocumentType.APPENDIX, saved.getValue().getFinalType());
        assertEquals(7L, saved.getValue().getReviewerUserId());
        assertFalse(saved.getValue().isConfirmed());
        assertEquals(DocumentStatus.LINK_REQUIRED, document.getStatus());
    }

    @Test
    void repeatedReviewAfterStatusChangeIsRejectedWithoutFeedback() {
        DocumentRepository documents = mock(DocumentRepository.class);
        ClassificationFeedbackRepository feedback = mock(ClassificationFeedbackRepository.class);
        Document document = new Document();
        document.setStatus(DocumentStatus.VERIFIED);
        when(documents.findById(42L)).thenReturn(Optional.of(document));
        DocumentReviewService service = new DocumentReviewService(
                documents, mock(DocumentRoutingService.class), mock(AiProcessingResultRepository.class),
                mock(DocumentMetadataExtractionService.class), mock(DocumentAuditService.class), feedback);

        assertThrows(Exception.class, () -> service.review(
                42L, new ManualReviewRequest(DocumentType.CONTRACT), 7L));
        verify(feedback, never()).save(any());
    }

    @Test
    void confirmationIsRecordedSeparatelyFromCorrection() {
        DocumentRepository documents = mock(DocumentRepository.class);
        AiProcessingResultRepository results = mock(AiProcessingResultRepository.class);
        ClassificationFeedbackRepository feedback = mock(ClassificationFeedbackRepository.class);
        Document document = new Document();
        ReflectionTestUtils.setField(document, "id", 43L);
        document.setStatus(DocumentStatus.REVIEW_REQUIRED);
        StoredFile file = new StoredFile();
        ReflectionTestUtils.setField(file, "id", 13L);
        document.setFile(file);
        AiProcessingResult result = new AiProcessingResult();
        result.setPredictedType(DocumentType.APPENDIX);
        when(documents.findById(43L)).thenReturn(Optional.of(document));
        when(results.findFirstByDocumentIdAndSourceFileIdOrderByCreatedAtDescIdDesc(43L, 13L))
                .thenReturn(Optional.of(result));
        DocumentReviewService service = new DocumentReviewService(
                documents, mock(DocumentRoutingService.class), results,
                mock(DocumentMetadataExtractionService.class), mock(DocumentAuditService.class), feedback);

        service.review(43L, new ManualReviewRequest(DocumentType.APPENDIX), 8L);

        ArgumentCaptor<ClassificationFeedback> saved = ArgumentCaptor.forClass(ClassificationFeedback.class);
        verify(feedback).save(saved.capture());
        assertTrue(saved.getValue().isConfirmed());
        assertEquals(DocumentType.APPENDIX, saved.getValue().getFinalType());
        assertEquals(8L, saved.getValue().getReviewerUserId());
    }
}
