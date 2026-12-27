package by.bsuir.docflow.docflow_backend.workspace.service;

import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.StoredFile;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentStatus;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentType;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import by.bsuir.docflow.docflow_backend.documents.service.ContractExpirationService;
import by.bsuir.docflow.docflow_backend.documents.service.DocumentAccessService;
import by.bsuir.docflow.docflow_backend.intelligence.model.ContractRiskAnalysis;
import by.bsuir.docflow.docflow_backend.intelligence.repository.ContractRiskAnalysisRepository;
import by.bsuir.docflow.docflow_backend.workflow.model.DocumentApprovalStep;
import by.bsuir.docflow.docflow_backend.workflow.model.enums.ApprovalStepStatus;
import by.bsuir.docflow.docflow_backend.workflow.repository.DocumentApprovalStepRepository;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class WorkspaceDashboardFilterTest {
    @Test
    void combinedFiltersLimitDocumentApprovalAndRiskCountsToTheSameDocuments() {
        var documents = mock(DocumentRepository.class);
        var access = mock(DocumentAccessService.class);
        var approvals = mock(DocumentApprovalStepRepository.class);
        var analyses = mock(ContractRiskAnalysisRepository.class);
        var service = new WorkspaceDashboardService(documents, access,
                new ContractExpirationService(), approvals, analyses);

        var selected = document(1L, DocumentType.CONTRACT, DocumentStatus.REVIEW_REQUIRED, 101L);
        var otherStatus = document(2L, DocumentType.CONTRACT, DocumentStatus.VERIFIED, 102L);
        var otherType = document(3L, DocumentType.APPENDIX, DocumentStatus.REVIEW_REQUIRED, 103L);
        when(documents.findAll()).thenReturn(List.of(selected, otherStatus, otherType));
        when(access.filterAccessibleDocuments(anyList())).thenAnswer(call -> call.getArgument(0));
        when(approvals.findAll()).thenReturn(List.of(step(selected), step(otherStatus)));
        when(analyses.findAll()).thenReturn(List.of(risk(selected, 101L), risk(otherStatus, 102L)));

        var result = service.getDashboard("CONTRACT", "REVIEW_REQUIRED", null);

        assertEquals(1, result.totalDocuments());
        assertEquals(1, result.reviewRequired());
        assertEquals(0, result.verified());
        assertEquals(1, result.approvalCycles());
        assertEquals(1, result.riskAnalyzedDocuments());
    }

    @Test
    void expirationFilterUsesCalculatedContractTerm() {
        var documents = mock(DocumentRepository.class);
        var access = mock(DocumentAccessService.class);
        var approvals = mock(DocumentApprovalStepRepository.class);
        var analyses = mock(ContractRiskAnalysisRepository.class);
        var service = new WorkspaceDashboardService(documents, access,
                new ContractExpirationService(), approvals, analyses);
        var soon = document(1L, DocumentType.CONTRACT, DocumentStatus.VERIFIED, 101L);
        soon.setValidTo(LocalDate.now().plusDays(10));
        var active = document(2L, DocumentType.CONTRACT, DocumentStatus.VERIFIED, 102L);
        active.setValidTo(LocalDate.now().plusDays(90));
        when(documents.findAll()).thenReturn(List.of(soon, active));
        when(access.filterAccessibleDocuments(anyList())).thenAnswer(call -> call.getArgument(0));
        when(approvals.findAll()).thenReturn(List.of());
        when(analyses.findAll()).thenReturn(List.of());

        var result = service.getDashboard(null, null, "EXPIRING_SOON");

        assertEquals(1, result.totalDocuments());
        assertEquals(1, result.expiringSoonContracts());
    }

    private Document document(long id, DocumentType type, DocumentStatus status, long fileId) {
        var document = new Document();
        ReflectionTestUtils.setField(document, "id", id);
        document.setDocumentType(type);
        document.setStatus(status);
        var file = new StoredFile();
        ReflectionTestUtils.setField(file, "id", fileId);
        document.setFile(file);
        return document;
    }

    private DocumentApprovalStep step(Document document) {
        var step = new DocumentApprovalStep();
        step.setDocument(document);
        step.setStatus(ApprovalStepStatus.PENDING);
        return step;
    }

    private ContractRiskAnalysis risk(Document document, long fileId) {
        var analysis = new ContractRiskAnalysis();
        analysis.setDocument(document);
        analysis.setSourceFileId(fileId);
        analysis.setRiskLevel("LOW");
        analysis.setRiskScore(10);
        return analysis;
    }
}
