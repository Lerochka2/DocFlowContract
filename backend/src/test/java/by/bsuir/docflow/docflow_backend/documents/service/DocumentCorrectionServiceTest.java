package by.bsuir.docflow.docflow_backend.documents.service;

import by.bsuir.docflow.docflow_backend.documents.dto.version.DocumentCorrectionPreviewResponse;
import by.bsuir.docflow.docflow_backend.documents.dto.version.CorrectionResubmitRequest;
import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.DocumentVersion;
import by.bsuir.docflow.docflow_backend.documents.model.StoredFile;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentStatus;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentType;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentLinkRepository;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentVersionRepository;
import by.bsuir.docflow.docflow_backend.intelligence.service.ContractRiskAnalysisService;
import by.bsuir.docflow.docflow_backend.workflow.model.DocumentApprovalStep;
import by.bsuir.docflow.docflow_backend.workflow.model.enums.ApprovalStepStatus;
import by.bsuir.docflow.docflow_backend.workflow.repository.DocumentApprovalStepRepository;
import by.bsuir.docflow.docflow_backend.workflow.service.DocumentRoutingService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DocumentCorrectionServiceTest {
    private final DocumentRepository documents = mock(DocumentRepository.class);
    private final DocumentLinkRepository links = mock(DocumentLinkRepository.class);
    private final DocumentApprovalStepRepository steps = mock(DocumentApprovalStepRepository.class);
    private final DocumentVersionRepository versions = mock(DocumentVersionRepository.class);
    private final DocumentAccessService access = mock(DocumentAccessService.class);
    private final DocumentAuditService audit = mock(DocumentAuditService.class);
    private final DocumentRoutingService routing = mock(DocumentRoutingService.class);
    private final ContractRiskAnalysisService risks = mock(ContractRiskAnalysisService.class);
    private final DocumentCorrectionPreviewService previews = mock(DocumentCorrectionPreviewService.class);
    private final DocumentCorrectionService service = new DocumentCorrectionService(
            documents, links, steps, versions, access, audit, routing, risks, previews);

    @Test
    void rejectsConfirmationForAReplacedFileBeforeRouting() {
        Document document = returnedDocument(DocumentType.CONTRACT);
        when(documents.findById(42L)).thenReturn(Optional.of(document));

        assertThrows(ResponseStatusException.class, () -> service.resubmitForReview(42L,
                new CorrectionResubmitRequest(11L, DocumentType.CONTRACT, true)));

        verifyNoInteractions(routing, risks, previews);
    }

    @Test
    void rejectsIncompleteOcrBeforeRouting() {
        Document document = returnedDocument(DocumentType.CONTRACT);
        readyVersion(document);
        when(previews.previewAndRecord(42L)).thenReturn(new DocumentCorrectionPreviewResponse(
                12L, null, null, true, true, true, List.of()));

        assertThrows(ResponseStatusException.class, () -> service.resubmitForReview(42L,
                new CorrectionResubmitRequest(12L, DocumentType.CONTRACT, true)));

        verifyNoInteractions(routing, risks);
    }

    @Test
    void appliesConfirmedRelatedTypeBeforeRouting() {
        Document document = returnedDocument(DocumentType.AMENDMENT_CHANGE);
        readyVersion(document);
        when(previews.previewAndRecord(42L)).thenReturn(new DocumentCorrectionPreviewResponse(
                12L, "APPENDIX", 0.91, false, false, false, List.of()));
        when(links.existsByChildDocumentId(42L)).thenReturn(true);

        assertEquals(DocumentStatus.LINKED, service.resubmitForReview(42L,
                new CorrectionResubmitRequest(12L, DocumentType.APPENDIX, true)));

        assertEquals(DocumentType.APPENDIX, document.getDocumentType());
        verify(routing).route(document);
        verifyNoInteractions(risks);
    }

    private Document returnedDocument(DocumentType type) {
        Document document = new Document();
        ReflectionTestUtils.setField(document, "id", 42L);
        StoredFile file = mock(StoredFile.class);
        when(file.getId()).thenReturn(12L);
        document.setFile(file);
        document.setStatus(DocumentStatus.RETURNED_FOR_CORRECTION);
        document.setDocumentType(type);
        when(documents.findById(42L)).thenReturn(Optional.of(document));
        return document;
    }

    private void readyVersion(Document document) {
        DocumentVersion current = new DocumentVersion();
        ReflectionTestUtils.setField(current, "id", 2L);
        DocumentVersion older = new DocumentVersion();
        ReflectionTestUtils.setField(older, "id", 1L);
        when(versions.findByDocumentIdAndFileId(42L, 12L)).thenReturn(Optional.of(current));
        DocumentApprovalStep step = mock(DocumentApprovalStep.class);
        when(step.getStatus()).thenReturn(ApprovalStepStatus.RETURNED);
        when(step.getDocumentVersion()).thenReturn(older);
        when(steps.findByDocumentIdOrderByStepOrderAsc(42L)).thenReturn(List.of(step));
    }
}
