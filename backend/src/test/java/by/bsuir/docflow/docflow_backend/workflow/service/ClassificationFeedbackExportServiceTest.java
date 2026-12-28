package by.bsuir.docflow.docflow_backend.workflow.service;

import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentType;
import by.bsuir.docflow.docflow_backend.workflow.model.ClassificationFeedback;
import by.bsuir.docflow.docflow_backend.workflow.repository.ClassificationFeedbackRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ClassificationFeedbackExportServiceTest {
    @Test
    void exportsHumanReviewedLabelsButNeverRecognizedTextOrReviewerId() {
        ClassificationFeedbackRepository repository = mock(ClassificationFeedbackRepository.class);
        ClassificationFeedback corrected = new ClassificationFeedback();
        ReflectionTestUtils.setField(corrected, "id", 17L);
        corrected.setDocumentId(10L);
        corrected.setSourceFileId(20L);
        corrected.setAiResultId(30L);
        corrected.setPredictedType(DocumentType.CONTRACT);
        corrected.setFinalType(DocumentType.APPENDIX);
        corrected.setReviewerUserId(99L);
        ClassificationFeedback agreed = new ClassificationFeedback();
        ReflectionTestUtils.setField(agreed, "id", 16L);
        agreed.setDocumentId(11L);
        agreed.setPredictedType(DocumentType.CONTRACT);
        agreed.setFinalType(DocumentType.CONTRACT);
        agreed.setConfirmed(true);
        when(repository.findAll(PageRequest.of(0, 50, Sort.by(Sort.Direction.DESC, "id"))))
                .thenReturn(new PageImpl<>(List.of(corrected, agreed)));

        var rows = new ClassificationFeedbackExportService(repository).list(null, 50);

        assertEquals(2, rows.size());
        assertTrue(rows.get(0).corrected());
        assertFalse(rows.get(1).corrected());
        assertEquals("APPENDIX", rows.get(0).finalType());
        String serialized = rows.toString();
        assertFalse(serialized.contains("99"));
        assertFalse(serialized.contains("recognizedText"));
    }
}
