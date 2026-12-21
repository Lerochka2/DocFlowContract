package by.bsuir.docflow.docflow_backend.documents.service;

import by.bsuir.docflow.docflow_backend.client.AiClient;
import by.bsuir.docflow.docflow_backend.documents.dto.version.DocumentCorrectionPreviewResponse;
import by.bsuir.docflow.docflow_backend.documents.dto.version.DocumentVersionComparisonResponse;
import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentStatus;
import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentType;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import by.bsuir.docflow.docflow_backend.intelligence.dto.AiAnalyzeResponse;
import by.bsuir.docflow.docflow_backend.intelligence.model.AiProcessingResult;
import by.bsuir.docflow.docflow_backend.intelligence.model.enums.AiProcessingStatus;
import by.bsuir.docflow.docflow_backend.intelligence.repository.AiProcessingResultRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Map;
import java.util.stream.Collectors;

/** проверяет тип и реквизиты исправленного PDF перед повторной отправкой. */
@Service
public class DocumentCorrectionPreviewService {
    private final DocumentRepository documents;
    private final DocumentAccessService access;
    private final AiClient ai;
    private final DocumentMetadataExtractionService metadataExtractor;
    private final AiProcessingResultRepository results;

    public DocumentCorrectionPreviewService(DocumentRepository documents,
                                            DocumentAccessService access,
                                            AiClient ai,
                                            DocumentMetadataExtractionService metadataExtractor,
                                            AiProcessingResultRepository results) {
        this.documents = documents;
        this.access = access;
        this.ai = ai;
        this.metadataExtractor = metadataExtractor;
        this.results = results;
    }

    @Transactional(readOnly = true)
    public DocumentCorrectionPreviewResponse preview(Long documentId) {
        Document document = getDocument(documentId);
        return toPreview(document, analyze(document));
    }

    /** сохраняет результат AI только при фактической повторной отправке. */
    @Transactional
    public DocumentCorrectionPreviewResponse previewAndRecord(Long documentId) {
        Document document = getDocument(documentId);
        AiAnalyzeResponse analysis = analyze(document);
        DocumentCorrectionPreviewResponse preview = toPreview(document, analysis);
        if (!preview.requiresOcr()) {
            AiProcessingResult result = new AiProcessingResult();
            result.setDocument(document);
            result.setSourceFileId(document.getFile().getId());
            result.setPredictedType(preview.predictedType() == null
                    ? null : DocumentType.valueOf(preview.predictedType()));
            if (preview.confidence() != null) {
                result.setConfidence(BigDecimal.valueOf(preview.confidence())
                        .setScale(5, RoundingMode.HALF_UP));
            }
            result.setClassificationAccepted(Boolean.TRUE.equals(analysis.getClassificationAccepted()));
            result.setReviewRequired(Boolean.TRUE.equals(analysis.getReviewRequired()));
            result.setRecognizedText(analysis.getText());
            result.setOcrUsed(preview.ocrUsed());
            result.setModelVersion(analysis.getModelVersion());
            result.setProbabilities(probabilitiesToJson(analysis.getProbabilities()));
            result.setProcessingStatus(AiProcessingStatus.SUCCESS);
            results.save(result);
        }
        return preview;
    }

    private Document getDocument(Long documentId) {
        Document document = documents.findById(documentId).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Документ не найден"));
        access.requireAccess(document);
        if (document.getStatus() != DocumentStatus.RETURNED_FOR_CORRECTION) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Проверка новой редакции доступна только для документа на доработке");
        }
        if (document.getFile() == null || document.getFile().getId() == null
                || document.getFile().getStoragePath() == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Текущий PDF не найден");
        }
        return document;
    }

    private AiAnalyzeResponse analyze(Document document) {
        AiAnalyzeResponse result;
        try {
            result = ai.analyze(Path.of(document.getFile().getStoragePath()));
        } catch (RuntimeException exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Не удалось проверить новую редакцию: AI-сервис недоступен", exception);
        }
        if (result == null) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AI-сервис не вернул результат");
        }
        return result;
    }

    private DocumentCorrectionPreviewResponse toPreview(Document document, AiAnalyzeResponse result) {
        boolean incomplete = Boolean.TRUE.equals(result.getRequiresOcr())
                || result.getText() == null || result.getText().isBlank();
        List<DocumentVersionComparisonResponse.MetadataChange> suggestions =
                incomplete ? List.of() : extractSuggestions(document, result.getText(),
                        knownType(result.getPredictedType()));
        return new DocumentCorrectionPreviewResponse(document.getFile().getId(),
                knownType(result.getPredictedType()), result.getConfidence(),
                Boolean.TRUE.equals(result.getReviewRequired()),
                Boolean.TRUE.equals(result.getOcrUsed()), incomplete, suggestions);
    }

    private String probabilitiesToJson(Map<String, Double> probabilities) {
        if (probabilities == null || probabilities.isEmpty()) return "{}";
        return probabilities.entrySet().stream()
                .map(entry -> "\"" + entry.getKey() + "\":" + entry.getValue())
                .collect(Collectors.joining(",", "{", "}"));
    }

    private String knownType(String predictedType) {
        if (predictedType == null) return null;
        try {
            return DocumentType.valueOf(predictedType).name();
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private List<DocumentVersionComparisonResponse.MetadataChange> extractSuggestions(Document document,
                                                                                       String recognizedText,
                                                                                       String predictedType) {
        Document extracted = new Document();
        extracted.setDocumentType(predictedType == null
                ? document.getDocumentType() : DocumentType.valueOf(predictedType));
        metadataExtractor.enrichFromRecognizedText(extracted, recognizedText);
        List<DocumentVersionComparisonResponse.MetadataChange> suggestions = new ArrayList<>();
        add(suggestions, "documentNumber", "Номер", document.getDocumentNumber(), extracted.getDocumentNumber());
        // дата документа из короткого PDF может оказаться датой действия, поэтому её не предлагаем автоматически.
        add(suggestions, "amount", "Сумма", document.getAmount(), extracted.getAmount());
        add(suggestions, "currency", "Валюта", document.getCurrency(), extracted.getCurrency());
        add(suggestions, "subject", "Предмет", document.getSubject(), extracted.getSubject());
        add(suggestions, "validFrom", "Начало действия", document.getValidFrom(), extracted.getValidFrom());
        add(suggestions, "validTo", "Окончание действия", document.getValidTo(), extracted.getValidTo());
        return suggestions;
    }

    private void add(List<DocumentVersionComparisonResponse.MetadataChange> suggestions, String field,
                     String label, Object current, Object extracted) {
        String newValue = normalized(extracted);
        if (newValue != null && !Objects.equals(normalized(current), newValue)) {
            suggestions.add(new DocumentVersionComparisonResponse.MetadataChange(
                    field, label, normalized(current), newValue));
        }
    }

    private String normalized(Object value) {
        if (value == null) return null;
        if (value instanceof BigDecimal number) return number.stripTrailingZeros().toPlainString();
        return value.toString().replace('\u00a0', ' ').replaceAll("\\s+", " ").trim();
    }
}
