package by.bsuir.docflow.docflow_backend.intelligence.service;

import by.bsuir.docflow.docflow_backend.documents.service.DocumentAccessService;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import by.bsuir.docflow.docflow_backend.intelligence.dto.AiProcessingResultResponse;
import by.bsuir.docflow.docflow_backend.intelligence.model.AiProcessingResult;
import by.bsuir.docflow.docflow_backend.intelligence.repository.AiProcessingResultRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/** получает историю и последний результат AI-обработки документа. */
@Service
public class AiProcessingQueryService {

    private final AiProcessingResultRepository aiProcessingResultRepository;
    private final DocumentAccessService documentAccessService;
    private final DocumentRepository documentRepository;

    public AiProcessingQueryService(
            AiProcessingResultRepository aiProcessingResultRepository,
            DocumentAccessService documentAccessService,
            DocumentRepository documentRepository
    ) {
        this.aiProcessingResultRepository =
                aiProcessingResultRepository;

        this.documentAccessService =
                documentAccessService;
        this.documentRepository = documentRepository;
    }

    @Transactional(readOnly = true)
    public List<AiProcessingResultResponse> getHistory(
            Long documentId
    ) {

        documentAccessService
                .requireAccess(
                        documentId
                );

        Long currentFileId = currentFileId(documentId);

        return aiProcessingResultRepository
                .findByDocumentIdOrderByCreatedAtDesc(
                        documentId
                )
                .stream()
                .map(result -> toResponse(result,
                        currentFileId != null
                                && currentFileId.equals(result.getSourceFileId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public AiProcessingResultResponse getLatest(
            Long documentId
    ) {

        documentAccessService
                .requireAccess(
                        documentId
                );

        Long fileId = currentFileId(documentId);
        if (fileId == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "У документа отсутствует текущий файл");
        }

        AiProcessingResult result =
                aiProcessingResultRepository
                        .findFirstByDocumentIdAndSourceFileIdOrderByCreatedAtDescIdDesc(
                                documentId, fileId
                        )
                        .orElseThrow(
                                () -> new ResponseStatusException(
                                        HttpStatus.NOT_FOUND,
                                        "Для документа с ID "
                                                + documentId
                                                + " отсутствуют результаты AI-анализа"
                                )
                        );

        return toResponse(
                result,
                true
        );
    }

    private Long currentFileId(Long documentId) {
        var document = documentRepository.findById(documentId).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Документ не найден"));
        return document.getFile() == null ? null : document.getFile().getId();
    }

    private AiProcessingResultResponse toResponse(
            AiProcessingResult result,
            boolean includeExplanation
    ) {

        return new AiProcessingResultResponse(
                result.getId(),
                result.getDocument().getId(),
                result.getSourceFileId(),
                result.getPredictedType() == null
                        ? null
                        : result.getPredictedType().name(),
                result.getConfidence(),
                Boolean.TRUE.equals(
                        result.getClassificationAccepted()
                ),
                Boolean.TRUE.equals(
                        result.getReviewRequired()
                ),
                Boolean.TRUE.equals(
                        result.getOcrUsed()
                ),
                result.getModelVersion(),
                result.getProcessingStatus() == null
                        ? null
                        : result.getProcessingStatus().name(),
                result.getProbabilities(),
                includeExplanation ? result.getExplanation() : null,
                result.getRecognizedText(),
                result.getProcessedAt(),
                result.getCreatedAt()
        );
    }
}
