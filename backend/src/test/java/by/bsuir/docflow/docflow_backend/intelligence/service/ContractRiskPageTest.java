package by.bsuir.docflow.docflow_backend.intelligence.service;

import by.bsuir.docflow.docflow_backend.client.AiClient;
import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.StoredFile;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentType;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import by.bsuir.docflow.docflow_backend.documents.service.DocumentAccessService;
import by.bsuir.docflow.docflow_backend.documents.service.DocumentAuditService;
import by.bsuir.docflow.docflow_backend.intelligence.dto.AiAnalyzeResponse;
import by.bsuir.docflow.docflow_backend.intelligence.dto.AiRiskAnalysisResponse;
import by.bsuir.docflow.docflow_backend.intelligence.dto.AiRiskFindingResponse;
import by.bsuir.docflow.docflow_backend.intelligence.model.ContractRiskAnalysis;
import by.bsuir.docflow.docflow_backend.intelligence.model.ContractRiskFinding;
import by.bsuir.docflow.docflow_backend.intelligence.repository.AiProcessingResultRepository;
import by.bsuir.docflow.docflow_backend.intelligence.repository.ContractRiskAnalysisRepository;
import by.bsuir.docflow.docflow_backend.workflow.service.DocumentRoutingService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ContractRiskPageTest {

    @Test
    void keepsAiPageNumberWhenSavingAndReadingRisk() {
        var documents = mock(DocumentRepository.class);
        var analyses = mock(ContractRiskAnalysisRepository.class);
        var aiClient = mock(AiClient.class);
        var service = new ContractRiskAnalysisService(
                documents, mock(AiProcessingResultRepository.class), analyses,
                mock(DocumentAccessService.class), mock(DocumentAuditService.class),
                mock(DocumentRoutingService.class), aiClient
        );

        var document = new Document();
        document.setDocumentType(DocumentType.CONTRACT);
        var file = mock(StoredFile.class);
        when(file.getId()).thenReturn(100L);
        when(file.getStoragePath()).thenReturn("contract.pdf");
        document.setFile(file);
        when(documents.findById(42L)).thenReturn(Optional.of(document));

        var extraction = new AiAnalyzeResponse();
        extraction.setText("Договор. За просрочку выплачивается пеня.");
        extraction.setPageTexts(List.of("Договор.", "", "За просрочку выплачивается пеня."));
        when(aiClient.analyze(any())).thenReturn(extraction);

        var risk = new AiRiskFindingResponse();
        risk.setCode("PENALTY");
        risk.setTitle("Неустойка");
        risk.setSeverity("MEDIUM");
        risk.setWeight(20);
        risk.setEvidence("За просрочку выплачивается пеня.");
        risk.setPageNumber(3);
        var aiResult = new AiRiskAnalysisResponse();
        aiResult.setRiskLevel("MEDIUM");
        aiResult.setRiskScore(20);
        aiResult.setRisks(List.of(risk));
        when(aiClient.analyzeRisks(extraction.getText(), extraction.getPageTexts()))
                .thenReturn(aiResult);
        when(analyses.save(any(ContractRiskAnalysis.class)))
                .thenAnswer(call -> call.getArgument(0));

        var result = service.analyze(42L);

        assertEquals(3, result.getRisks().getFirst().getPageNumber());
        assertEquals(100L, result.getSourceFileId());
        verify(aiClient).analyzeRisks(extraction.getText(), extraction.getPageTexts());
    }

    @Test
    void doesNotLinkOldRiskToAReplacedPdf() {
        var documents = mock(DocumentRepository.class);
        var analyses = mock(ContractRiskAnalysisRepository.class);
        var service = new ContractRiskAnalysisService(
                documents, mock(AiProcessingResultRepository.class), analyses,
                mock(DocumentAccessService.class), mock(DocumentAuditService.class),
                mock(DocumentRoutingService.class), mock(AiClient.class)
        );
        var document = new Document();
        document.setDocumentType(DocumentType.CONTRACT);
        var currentFile = mock(StoredFile.class);
        when(currentFile.getId()).thenReturn(101L);
        document.setFile(currentFile);
        when(documents.findById(42L)).thenReturn(Optional.of(document));

        var oldAnalysis = new ContractRiskAnalysis();
        oldAnalysis.setAnalyzedAt(LocalDateTime.now().plusDays(1));
        oldAnalysis.setSourceFileId(100L);
        var finding = new ContractRiskFinding();
        finding.setRiskCode("PENALTY");
        finding.setTitle("Неустойка");
        finding.setSeverity("MEDIUM");
        finding.setRiskWeight(20);
        finding.setPageNumber(2);
        oldAnalysis.addFinding(finding);
        when(analyses.findFirstByDocumentIdAndSourceFileIdOrderByAnalyzedAtDescIdDesc(42L, 101L))
                .thenReturn(Optional.of(oldAnalysis));

        assertEquals(Optional.empty(), service.findLatest(42L));
    }

    @Test
    void retainsPageForTheSameFileEvenIfTimestampsAreOutOfOrder() {
        var documents = mock(DocumentRepository.class);
        var analyses = mock(ContractRiskAnalysisRepository.class);
        var service = new ContractRiskAnalysisService(
                documents, mock(AiProcessingResultRepository.class), analyses,
                mock(DocumentAccessService.class), mock(DocumentAuditService.class),
                mock(DocumentRoutingService.class), mock(AiClient.class)
        );
        var document = new Document();
        document.setDocumentType(DocumentType.CONTRACT);
        var currentFile = mock(StoredFile.class);
        when(currentFile.getId()).thenReturn(100L);
        document.setFile(currentFile);
        when(documents.findById(42L)).thenReturn(Optional.of(document));

        var analysis = new ContractRiskAnalysis();
        analysis.setSourceFileId(100L);
        analysis.setAnalyzedAt(LocalDateTime.now().minusDays(1));
        var finding = new ContractRiskFinding();
        finding.setPageNumber(2);
        analysis.addFinding(finding);
        when(analyses.findFirstByDocumentIdAndSourceFileIdOrderByAnalyzedAtDescIdDesc(42L, 100L))
                .thenReturn(Optional.of(analysis));

        assertEquals(2, service.findLatest(42L).orElseThrow().getRisks().getFirst().getPageNumber());
    }
}
