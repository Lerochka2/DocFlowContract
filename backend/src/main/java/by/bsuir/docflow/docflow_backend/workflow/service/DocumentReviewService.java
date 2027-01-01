package by.bsuir.docflow.docflow_backend.workflow.service;

import by.bsuir.docflow.docflow_backend.documents.service.DocumentAuditService;
import by.bsuir.docflow.docflow_backend.documents.service.DocumentMetadataExtractionService;
import by.bsuir.docflow.docflow_backend.workflow.dto.ManualReviewRequest;
import by.bsuir.docflow.docflow_backend.workflow.dto.ManualReviewResponse;
import by.bsuir.docflow.docflow_backend.intelligence.model.AiProcessingResult;
import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.workflow.model.DocumentRoute;
import by.bsuir.docflow.docflow_backend.workflow.model.ClassificationFeedback;
import by.bsuir.docflow.docflow_backend.workflow.repository.ClassificationFeedbackRepository;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentAuditEventType;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentStatus;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentType;
import by.bsuir.docflow.docflow_backend.exception.DocumentNotFoundException;
import by.bsuir.docflow.docflow_backend.intelligence.repository.AiProcessingResultRepository;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** обрабатывает ручную проверку документа и результат AI-классификации. */
@Service
public class DocumentReviewService {

    private final DocumentRepository documentRepository;
    private final DocumentRoutingService documentRoutingService;
    private final AiProcessingResultRepository aiProcessingResultRepository;
    private final DocumentMetadataExtractionService
            documentMetadataExtractionService;
    private final DocumentAuditService documentAuditService;
    private final ClassificationFeedbackRepository classificationFeedbackRepository;

    public DocumentReviewService(
            DocumentRepository documentRepository,
            DocumentRoutingService documentRoutingService,
            AiProcessingResultRepository aiProcessingResultRepository,
            DocumentMetadataExtractionService
                    documentMetadataExtractionService,
            DocumentAuditService documentAuditService,
            ClassificationFeedbackRepository classificationFeedbackRepository
    ) {
        this.documentRepository =
                documentRepository;

        this.documentRoutingService =
                documentRoutingService;

        this.aiProcessingResultRepository =
                aiProcessingResultRepository;

        this.documentMetadataExtractionService =
                documentMetadataExtractionService;

        this.documentAuditService =
                documentAuditService;
        this.classificationFeedbackRepository = classificationFeedbackRepository;
    }

    /** подтверждает или исправляет тип документа после неуверенного AI-анализа. */
    @Transactional
    public ManualReviewResponse review(
            Long documentId,
            ManualReviewRequest request,
            Long reviewerUserId
    ) {

        Document document =
                documentRepository
                        .findById(documentId)
                        .orElseThrow(
                                () -> new DocumentNotFoundException(
                                        "Документ с ID "
                                                + documentId
                                                + " не найден"
                                )
                        );

        if (
                request == null
                        || request.documentType() == null
                        || request.documentType() == DocumentType.OTHER
        ) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Необходимо указать тип документа"
            );
        }

        if (
                document.getStatus()
                        != DocumentStatus.REVIEW_REQUIRED
        ) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Ручная проверка доступна только для документов со статусом REVIEW_REQUIRED"
            );
        }

        AiProcessingResult latestAiResult =
                getLatestAiResult(document);

        DocumentType predictedType =
                latestAiResult == null
                        ? null
                        : latestAiResult.getPredictedType();

        DocumentType selectedType =
                request.documentType();

        boolean classificationConfirmed =
                predictedType != null
                        && predictedType == selectedType;

        ClassificationFeedback feedback = new ClassificationFeedback();
        feedback.setDocumentId(document.getId());
        feedback.setSourceFileId(document.getFile() == null ? null : document.getFile().getId());
        feedback.setAiResultId(latestAiResult == null ? null : latestAiResult.getId());
        feedback.setPredictedType(predictedType);
        feedback.setFinalType(selectedType);
        feedback.setConfidence(latestAiResult == null ? null : latestAiResult.getConfidence());
        feedback.setModelVersion(latestAiResult == null ? null : latestAiResult.getModelVersion());
        feedback.setReviewerUserId(reviewerUserId);
        feedback.setConfirmed(classificationConfirmed);
        classificationFeedbackRepository.save(feedback);

        document.setDocumentType(
                selectedType
        );

        enrichMetadataFromLatestAiResult(
                document,
                latestAiResult
        );

        if (
                selectedType
                        == DocumentType.CONTRACT
        ) {

            document.setStatus(
                    DocumentStatus.VERIFIED
            );

            documentRepository.save(
                    document
            );

            DocumentRoute route =
                    documentRoutingService.route(
                            document
                    );

            recordClassificationAudit(
                    document,
                    predictedType,
                    selectedType,
                    classificationConfirmed
            );

            return new ManualReviewResponse(
                    document.getId(),
                    document.getDocumentType().name(),
                    document.getStatus().name(),
                    route.getRoutingTarget().name(),
                    route.getRoutingStatus().name()
            );
        }

        document.setStatus(
                DocumentStatus.LINK_REQUIRED
        );

        documentRepository.save(
                document
        );

        recordClassificationAudit(
                document,
                predictedType,
                selectedType,
                classificationConfirmed
        );

        return new ManualReviewResponse(
                document.getId(),
                document.getDocumentType().name(),
                document.getStatus().name(),
                null,
                null
        );
    }

    private AiProcessingResult getLatestAiResult(Document document) {
        Long fileId = document.getFile() == null
                ? null : document.getFile().getId();
        if (fileId == null) return null;
        return aiProcessingResultRepository
                .findFirstByDocumentIdAndSourceFileIdOrderByCreatedAtDescIdDesc(
                        document.getId(), fileId
                )
                .orElse(null);
    }

    private void enrichMetadataFromLatestAiResult(
            Document document,
            AiProcessingResult latestResult
    ) {

        if (latestResult == null) {
            return;
        }

        String recognizedText =
                latestResult.getRecognizedText();

        if (
                recognizedText == null
                        || recognizedText.isBlank()
        ) {
            return;
        }

        documentMetadataExtractionService
                .enrichFromRecognizedText(
                        document,
                        recognizedText
                );
    }

    private void recordClassificationAudit(
            Document document,
            DocumentType predictedType,
            DocumentType selectedType,
            boolean classificationConfirmed
    ) {

        DocumentAuditEventType eventType =
                classificationConfirmed
                        ? DocumentAuditEventType.CLASSIFICATION_CONFIRMED
                        : DocumentAuditEventType.CLASSIFICATION_CHANGED;

        String description =
                classificationConfirmed
                        ? "AI-классификация подтверждена вручную"
                        : "AI-классификация изменена вручную";

        String details =
                "Тип, предложенный AI: "
                        + formatDocumentType(
                                predictedType
                        )
                        + "\nИтоговый тип: "
                        + formatDocumentType(
                                selectedType
                        )
                        + "\nСтатус документа после проверки: "
                        + (
                                document.getStatus() == null
                                        ? "не указан"
                                        : document.getStatus().name()
                        );

        documentAuditService.recordUserEvent(
                document,
                eventType,
                description,
                details
        );
    }

    private String formatDocumentType(
            DocumentType documentType
    ) {

        if (documentType == null) {
            return "не указан";
        }

        return documentType.name();
    }
}
