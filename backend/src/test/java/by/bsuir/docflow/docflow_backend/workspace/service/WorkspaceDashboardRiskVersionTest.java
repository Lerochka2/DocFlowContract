package by.bsuir.docflow.docflow_backend.workspace.service;

import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.StoredFile;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentType;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import by.bsuir.docflow.docflow_backend.documents.service.ContractExpirationService;
import by.bsuir.docflow.docflow_backend.documents.service.DocumentAccessService;
import by.bsuir.docflow.docflow_backend.intelligence.model.ContractRiskAnalysis;
import by.bsuir.docflow.docflow_backend.intelligence.repository.ContractRiskAnalysisRepository;
import by.bsuir.docflow.docflow_backend.workflow.repository.DocumentApprovalStepRepository;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class WorkspaceDashboardRiskVersionTest {

    @Test
    void countsOnlyAnalysisOfCurrentPdfEvenIfOldAnalysisFinishedLater() {
        var documents = mock(DocumentRepository.class);
        var access = mock(DocumentAccessService.class);
        var approvals = mock(DocumentApprovalStepRepository.class);
        var analyses = mock(ContractRiskAnalysisRepository.class);
        var service = new WorkspaceDashboardService(documents, access,
                new ContractExpirationService(), approvals, analyses);

        var document = new Document();
        ReflectionTestUtils.setField(document, "id", 42L);
        document.setDocumentType(DocumentType.CONTRACT);
        var currentFile = new StoredFile();
        ReflectionTestUtils.setField(currentFile, "id", 101L);
        document.setFile(currentFile);
        var oldAnalysis = risk(document, 100L, "HIGH", LocalDateTime.now());
        var currentAnalysis = risk(document, 101L, "LOW", LocalDateTime.now().minusMinutes(1));
        when(documents.findAll()).thenReturn(List.of(document));
        when(access.filterAccessibleDocuments(anyList())).thenAnswer(call -> call.getArgument(0));
        when(approvals.findAll()).thenReturn(List.of());
        when(analyses.findAll()).thenReturn(List.of(oldAnalysis, currentAnalysis));

        var result = service.getDashboard();

        assertEquals(1, result.riskAnalyzedDocuments());
        assertEquals(1, result.lowRiskContracts());
        assertEquals(0, result.highRiskContracts());
    }

    private ContractRiskAnalysis risk(Document document, Long fileId, String level, LocalDateTime analyzedAt) {
        var analysis = new ContractRiskAnalysis();
        analysis.setDocument(document);
        analysis.setSourceFileId(fileId);
        analysis.setRiskLevel(level);
        analysis.setRiskScore(level.equals("HIGH") ? 80 : 10);
        analysis.setAnalyzedAt(analyzedAt);
        return analysis;
    }
}
