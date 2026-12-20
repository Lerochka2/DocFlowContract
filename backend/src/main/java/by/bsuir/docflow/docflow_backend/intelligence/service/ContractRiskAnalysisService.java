package by.bsuir.docflow.docflow_backend.intelligence.service;

import by.bsuir.docflow.docflow_backend.documents.service.DocumentAccessService;
import by.bsuir.docflow.docflow_backend.documents.service.DocumentAuditService;
import by.bsuir.docflow.docflow_backend.workflow.service.DocumentRoutingService;
import by.bsuir.docflow.docflow_backend.client.AiClient;
import by.bsuir.docflow.docflow_backend.intelligence.dto.ContractRiskAnalysisResponse;
import by.bsuir.docflow.docflow_backend.intelligence.dto.AiRiskAnalysisResponse;
import by.bsuir.docflow.docflow_backend.intelligence.dto.AiRiskFindingResponse;
import by.bsuir.docflow.docflow_backend.intelligence.model.AiProcessingResult;
import by.bsuir.docflow.docflow_backend.intelligence.model.ContractRiskAnalysis;
import by.bsuir.docflow.docflow_backend.intelligence.model.ContractRiskFinding;
import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentAuditEventType;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentStatus;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentType;
import by.bsuir.docflow.docflow_backend.exception.DocumentNotFoundException;
import by.bsuir.docflow.docflow_backend.intelligence.repository.AiProcessingResultRepository;
import by.bsuir.docflow.docflow_backend.intelligence.repository.ContractRiskAnalysisRepository;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** запускает анализ рисков договора и сохраняет найденные риски. */
@Service
public class ContractRiskAnalysisService {

    private final DocumentRepository documentRepository;
    private final AiProcessingResultRepository aiProcessingResultRepository;
    private final ContractRiskAnalysisRepository contractRiskAnalysisRepository;
    private final DocumentAccessService documentAccessService;
    private final DocumentAuditService documentAuditService;
    private final DocumentRoutingService documentRoutingService;
    private final AiClient aiClient;

    public ContractRiskAnalysisService(
            DocumentRepository documentRepository,
            AiProcessingResultRepository aiProcessingResultRepository,
            ContractRiskAnalysisRepository contractRiskAnalysisRepository,
            DocumentAccessService documentAccessService,
            DocumentAuditService documentAuditService,
            DocumentRoutingService documentRoutingService,
            AiClient aiClient
    ) {
        this.documentRepository =
                documentRepository;

        this.aiProcessingResultRepository =
                aiProcessingResultRepository;

        this.contractRiskAnalysisRepository =
                contractRiskAnalysisRepository;

        this.documentAccessService =
                documentAccessService;

        this.documentAuditService =
                documentAuditService;

        this.documentRoutingService =
                documentRoutingService;

        this.aiClient =
                aiClient;
    }

    @Transactional
    /** получает оценку рисков договора и сохраняет найденные условия. */
    public ContractRiskAnalysisResponse analyze(
            Long documentId
    ) {

        Document document =
                getAccessibleContract(
                        documentId
                );
        if (
                document.getFile() == null
                        ||
                document.getFile().getStoragePath() == null
                        ||
                document.getFile().getStoragePath().isBlank()
        ) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "У документа отсутствует текущий файл для AI-анализа"
            );
        }

        Long sourceFileId = document.getFile().getId();


        /*
         * ВАЖНО:
         * анализируем именно текущий файл документа.
         *
         * После загрузки v2 document.file уже указывает
         * на новую редакцию, поэтому старый recognizedText
         * от v1 больше не используется.
         */
        by.bsuir.docflow.docflow_backend.intelligence.dto.AiAnalyzeResponse
                currentDocumentAnalysis =
                aiClient.analyze(
                        java.nio.file.Path.of(
                                document
                                        .getFile()
                                        .getStoragePath()
                        )
                );


        String currentRecognizedText =
                currentDocumentAnalysis.getText();


        if (
                currentRecognizedText == null
                        ||
                currentRecognizedText.isBlank()
        ) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "AI не удалось получить текст текущей версии договора"
            );
        }


        AiRiskAnalysisResponse aiResponse =
                aiClient.analyzeRisks(
                        currentRecognizedText,
                        currentDocumentAnalysis.getPageTexts()
                );

        ContractRiskAnalysis analysis =
                new ContractRiskAnalysis();

        analysis.setDocument(
                document
        );
        analysis.setSourceFileId(sourceFileId);

        analysis.setRiskLevel(
                aiResponse.getRiskLevel()
        );

        analysis.setRiskScore(
                aiResponse.getRiskScore()
        );

        analysis.setSummary(
                aiResponse.getSummary()
        );

        analysis.setAnalyzerVersion(
                aiResponse.getAnalyzerVersion()
        );

        if (aiResponse.getRisks() != null) {

            for (
                    AiRiskFindingResponse aiFinding
                    : aiResponse.getRisks()
            ) {

                ContractRiskFinding finding =
                        new ContractRiskFinding();

                finding.setRiskCode(
                        aiFinding.getCode()
                );

                finding.setTitle(
                        aiFinding.getTitle()
                );

                finding.setSeverity(
                        aiFinding.getSeverity()
                );

                finding.setRiskWeight(
                        aiFinding.getWeight()
                );

                finding.setEvidence(
                        aiFinding.getEvidence()
                );

                finding.setPageNumber(
                        aiFinding.getPageNumber()
                );

                finding.setExplanation(
                        aiFinding.getExplanation()
                );

                finding.setRecommendation(
                        aiFinding.getRecommendation()
                );

                analysis.addFinding(
                        finding
                );
            }
        }

        ContractRiskAnalysis savedAnalysis =
                contractRiskAnalysisRepository.save(
                        analysis
                );

        int riskCount =
                savedAnalysis
                        .getFindings()
                        .size();

        String auditDetails =
                "Уровень риска: "
                        + savedAnalysis.getRiskLevel()
                        + "; индекс риска: "
                        + savedAnalysis.getRiskScore()
                        + "/100"
                        + "; найдено условий: "
                        + riskCount
                        + "; анализатор: "
                        + savedAnalysis.getAnalyzerVersion();

        documentAuditService.recordUserEvent(
                document,
                DocumentAuditEventType.RISK_ANALYSIS_COMPLETED,
                "Выполнен анализ рисков договора",
                auditDetails
        );

        if (
                document.getStatus()
                        == DocumentStatus.VERIFIED
        ) {

            documentRoutingService.route(
                    document
            );
        }

        return toResponse(
                savedAnalysis
        );
    }

    @Transactional(readOnly = true)
    public Optional<ContractRiskAnalysisResponse> findLatest(
            Long documentId
    ) {

        Document document = getAccessibleContract(
                documentId
        );

        if (document.getFile() == null || document.getFile().getId() == null) {
            return Optional.empty();
        }

        return contractRiskAnalysisRepository
                .findFirstByDocumentIdAndSourceFileIdOrderByAnalyzedAtDescIdDesc(
                        documentId,
                        document.getFile().getId()
                )
                .filter(analysis -> document.getFile().getId().equals(analysis.getSourceFileId()))
                .map(this::toResponse);
    }

    private Document getAccessibleContract(
            Long documentId
    ) {

        Document document =
                documentRepository
                        .findById(
                                documentId
                        )
                        .orElseThrow(() ->
                                new DocumentNotFoundException(
                                        "Документ с ID "
                                                + documentId
                                                + " не найден"
                                )
                        );

        documentAccessService.requireAccess(
                document
        );

        if (
                document.getDocumentType()
                        != DocumentType.CONTRACT
        ) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Анализ рисков доступен только для договоров"
            );
        }

        return document;
    }

    private ContractRiskAnalysisResponse toResponse(
            ContractRiskAnalysis analysis
    ) {

        ContractRiskAnalysisResponse response =
                new ContractRiskAnalysisResponse();

        response.setAnalysisId(
                analysis.getId()
        );
        response.setSourceFileId(analysis.getSourceFileId());

        response.setRiskLevel(
                analysis.getRiskLevel()
        );

        response.setRiskScore(
                analysis.getRiskScore()
        );

        response.setSummary(
                analysis.getSummary()
        );

        response.setAnalyzerVersion(
                analysis.getAnalyzerVersion()
        );

        response.setAnalyzedAt(
                analysis.getAnalyzedAt()
        );

        List<AiRiskFindingResponse> risks =
                new ArrayList<>();

        for (
                ContractRiskFinding finding
                : analysis.getFindings()
        ) {

            AiRiskFindingResponse risk =
                    new AiRiskFindingResponse();

            risk.setCode(
                    finding.getRiskCode()
            );

            risk.setTitle(
                    finding.getTitle()
            );

            risk.setSeverity(
                    finding.getSeverity()
            );

            risk.setWeight(
                    finding.getRiskWeight()
            );

            risk.setEvidence(
                    finding.getEvidence()
            );

            risk.setPageNumber(
                    finding.getPageNumber()
            );

            risk.setExplanation(
                    finding.getExplanation()
            );

            risk.setRecommendation(
                    finding.getRecommendation()
            );

            risks.add(
                    risk
            );
        }

        response.setRisks(
                risks
        );

        response.setRiskCount(
                risks.size()
        );

        return response;
    }
}
