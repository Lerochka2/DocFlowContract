package by.bsuir.docflow.docflow_backend.documents.service;

import by.bsuir.docflow.docflow_backend.intelligence.service.ContractRiskAnalysisService;
import by.bsuir.docflow.docflow_backend.documents.dto.version.CorrectionResubmitRequest;
import by.bsuir.docflow.docflow_backend.workflow.service.DocumentRoutingService;
import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.workflow.model.DocumentApprovalStep;
import by.bsuir.docflow.docflow_backend.documents.model.DocumentVersion;
import by.bsuir.docflow.docflow_backend.workflow.model.enums.ApprovalStepStatus;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentAuditEventType;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentStatus;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentType;
import by.bsuir.docflow.docflow_backend.exception.DocumentNotFoundException;
import by.bsuir.docflow.docflow_backend.workflow.repository.DocumentApprovalStepRepository;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentLinkRepository;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentVersionRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** возвращает исправленный документ на повторную проверку. */
@Service
public class DocumentCorrectionService {

    private final DocumentRepository documentRepository;
    private final DocumentLinkRepository documentLinkRepository;
    private final DocumentApprovalStepRepository approvalStepRepository;
    private final DocumentVersionRepository documentVersionRepository;
    private final DocumentAccessService documentAccessService;
    private final DocumentAuditService documentAuditService;
    private final DocumentRoutingService documentRoutingService;
    private final ContractRiskAnalysisService contractRiskAnalysisService;
    private final DocumentCorrectionPreviewService correctionPreviewService;


    public DocumentCorrectionService(
            DocumentRepository documentRepository,
            DocumentLinkRepository documentLinkRepository,
            DocumentApprovalStepRepository approvalStepRepository,
            DocumentVersionRepository documentVersionRepository,
            DocumentAccessService documentAccessService,
            DocumentAuditService documentAuditService,
            DocumentRoutingService documentRoutingService,
            ContractRiskAnalysisService contractRiskAnalysisService,
            DocumentCorrectionPreviewService correctionPreviewService
    ) {

        this.documentRepository =
                documentRepository;

        this.documentLinkRepository =
                documentLinkRepository;

        this.approvalStepRepository =
                approvalStepRepository;

        this.documentVersionRepository =
                documentVersionRepository;

        this.documentAccessService =
                documentAccessService;

        this.documentAuditService =
                documentAuditService;

        this.documentRoutingService =
                documentRoutingService;

        this.contractRiskAnalysisService =
                contractRiskAnalysisService;
        this.correctionPreviewService = correctionPreviewService;
    }


    @Transactional
    /** возвращает исправленный документ на повторную проверку. */
    public DocumentStatus resubmitForReview(
            Long documentId,
            CorrectionResubmitRequest request
    ) {

        Document document =
                documentRepository
                        .findById(
                                documentId
                        )
                        .orElseThrow(
                                () ->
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
                document.getStatus()
                        != DocumentStatus.RETURNED_FOR_CORRECTION
        ) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Повторно направить на проверку можно только документ, возвращённый на доработку"
            );
        }


        if (request == null || request.fileId() == null || request.documentType() == null
                || request.documentType() == DocumentType.OTHER
                || !request.metadataReviewed()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Проверьте тип и реквизиты исправленной версии перед отправкой");
        }

        if (document.getFile() == null
                || !request.fileId().equals(document.getFile().getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "После проверки файл изменился. Проверьте текущую версию повторно");
        }


        requireNewVersionAfterReturn(
                document
        );

        DocumentType previousType = document.getDocumentType();
        DocumentType selectedType = request.documentType();
        if (selectedType == DocumentType.CONTRACT
                && previousType != DocumentType.CONTRACT
                && documentLinkRepository.existsByChildDocumentId(documentId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Документ уже привязан к договору. Для смены его типа на договор требуется снять привязку");
        }


        DocumentStatus targetStatus;


        if (
                selectedType
                        == DocumentType.CONTRACT
        ) {

            targetStatus =
                    DocumentStatus.VERIFIED;

        } else {

            boolean linkExists =
                    documentLinkRepository
                            .existsByChildDocumentId(
                                    document.getId()
                            );


            if (!linkExists) {

                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Перед повторной отправкой на проверку документ должен быть привязан к основному договору"
                );
            }


            targetStatus =
                    DocumentStatus.LINKED;
        }

        var preview = correctionPreviewService.previewAndRecord(documentId);
        if (!request.fileId().equals(preview.fileId()) || preview.requiresOcr()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Текст текущего PDF распознан не полностью. Загрузите читаемый файл и повторите проверку");
        }

        document.setDocumentType(selectedType);


        document.setStatus(
                targetStatus
        );


        documentRepository.save(
                document
        );


        /*
         * Повторно запускаем маршрутизацию.
         *
         * Старый этап согласования остаётся
         * RETURNED в истории.
         *
         * ApprovalWorkflowService создаст
         * новый этап PENDING.
         */
        if (
                selectedType
                        == DocumentType.CONTRACT
        ) {

            /*
             * Для исправленной версии договора сначала
             * выполняем новый AI-анализ риска.
             *
             * Только после этого выбирается специалист.
             */
            contractRiskAnalysisService.analyze(
                    documentId
            );
        }


        documentRoutingService.route(
                document
        );


        documentAuditService.recordUserEvent(
                document,
                DocumentAuditEventType.RESUBMITTED_FOR_REVIEW,
                "Документ повторно направлен специалисту на проверку",
                "Новый статус: "
                        + targetStatus.name()
                        + "\nТип: " + selectedType.name()
        );


        return targetStatus;
    }

    private void requireNewVersionAfterReturn(
            Document document
    ) {

        if (
                document.getFile() == null
                        ||
                document.getFile()
                        .getId() == null
        ) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "У документа отсутствует текущий файл"
            );
        }

        DocumentVersion currentVersion =
                documentVersionRepository
                        .findByDocumentIdAndFileId(
                                document.getId(),
                                document.getFile()
                                        .getId()
                        )
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.CONFLICT,
                                                "Текущая версия документа не зарегистрирована"
                                        )
                        );

        DocumentApprovalStep latestReturnedStep =
                null;

        for (
                DocumentApprovalStep step
                : approvalStepRepository
                        .findByDocumentIdOrderByStepOrderAsc(
                                document.getId()
                        )
        ) {

            if (
                    step.getStatus()
                            == ApprovalStepStatus.RETURNED
            ) {

                latestReturnedStep =
                        step;
            }
        }

        if (latestReturnedStep == null) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Не найден этап, на котором документ был возвращён на доработку"
            );
        }

        DocumentVersion returnedVersion =
                latestReturnedStep
                        .getDocumentVersion();

        if (returnedVersion == null) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Для возвращённого этапа не определена версия документа"
            );
        }

        if (
                returnedVersion.getId()
                        .equals(
                                currentVersion.getId()
                        )
        ) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Перед повторной отправкой необходимо загрузить новую версию документа"
            );
        }
    }
}
