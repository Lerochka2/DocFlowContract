package by.bsuir.docflow.docflow_backend.documents.service;

import by.bsuir.docflow.docflow_backend.client.AiClient;
import by.bsuir.docflow.docflow_backend.documents.dto.version.DocumentVersionComparisonResponse;
import by.bsuir.docflow.docflow_backend.documents.model.Document;
import by.bsuir.docflow.docflow_backend.documents.model.DocumentVersion;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentRepository;
import by.bsuir.docflow.docflow_backend.documents.repository.DocumentVersionRepository;
import by.bsuir.docflow.docflow_backend.intelligence.dto.AiAnalyzeResponse;
import by.bsuir.docflow.docflow_backend.intelligence.model.ContractRiskAnalysis;
import by.bsuir.docflow.docflow_backend.intelligence.repository.ContractRiskAnalysisRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Path;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** сравнивает две редакции PDF, не меняя документ и сохранённые реквизиты. */
@Service
public class DocumentVersionComparisonService {
    private final DocumentRepository documents;
    private final DocumentVersionRepository versions;
    private final DocumentAccessService access;
    private final AiClient ai;
    private final DocumentMetadataExtractionService metadataExtractor;
    private final ContractRiskAnalysisRepository risks;
    private final VersionTextDiffer differ;

    public DocumentVersionComparisonService(DocumentRepository documents,
                                            DocumentVersionRepository versions,
                                            DocumentAccessService access,
                                            AiClient ai,
                                            DocumentMetadataExtractionService metadataExtractor,
                                            ContractRiskAnalysisRepository risks,
                                            VersionTextDiffer differ) {
        this.documents = documents;
        this.versions = versions;
        this.access = access;
        this.ai = ai;
        this.metadataExtractor = metadataExtractor;
        this.risks = risks;
        this.differ = differ;
    }

    @Transactional(readOnly = true)
    public DocumentVersionComparisonResponse compare(Long documentId, Long oldId, Long newId) {
        Document document = documents.findById(documentId).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Документ не найден"));
        access.requireAccess(document);
        DocumentVersion oldVersion = getVersion(documentId, oldId);
        DocumentVersion newVersion = getVersion(documentId, newId);
        if (oldVersion.getVersionNumber() >= newVersion.getVersionNumber()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Выберите более раннюю и более позднюю версии");
        }
        AiAnalyzeResponse oldText = analyze(oldVersion);
        AiAnalyzeResponse newText = analyze(newVersion);
        List<VersionTextDiffer.Change> changes;
        try {
            changes = differ.compare(oldText.getPageTexts(), newText.getPageTexts());
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, exception.getMessage());
        }

        Document oldMetadata = extractMetadata(document, oldText.getText());
        Document newMetadata = extractMetadata(document, newText.getText());
        List<DocumentVersionComparisonResponse.MetadataChange> metadataChanges =
                metadataChanges(oldMetadata, newMetadata);
        return new DocumentVersionComparisonResponse(oldId, newId,
                Boolean.TRUE.equals(oldText.getOcrUsed()), Boolean.TRUE.equals(newText.getOcrUsed()),
                changes, metadataChanges, risk(documentId, oldVersion), risk(documentId, newVersion));
    }

    private DocumentVersion getVersion(Long documentId, Long versionId) {
        DocumentVersion version = versions.findById(versionId).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Версия документа не найдена"));
        if (version.getDocument() == null || !documentId.equals(version.getDocument().getId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Версия не относится к указанному документу");
        }
        return version;
    }

    private AiAnalyzeResponse analyze(DocumentVersion version) {
        if (version.getFile() == null || version.getFile().getStoragePath() == null
                || version.getFile().getStoragePath().isBlank()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Файл версии отсутствует");
        }
        AiAnalyzeResponse result = ai.analyze(Path.of(version.getFile().getStoragePath()));
        if (result == null || Boolean.TRUE.equals(result.getRequiresOcr())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Текст одной из версий PDF распознан не полностью; сравнение может быть неверным");
        }
        return result;
    }

    private Document extractMetadata(Document source, String text) {
        Document result = new Document();
        result.setDocumentType(source.getDocumentType());
        metadataExtractor.enrichFromRecognizedText(result, text);
        return result;
    }

    private List<DocumentVersionComparisonResponse.MetadataChange> metadataChanges(Document oldDoc, Document newDoc) {
        List<DocumentVersionComparisonResponse.MetadataChange> result = new ArrayList<>();
        add(result, "documentNumber", "Номер", oldDoc.getDocumentNumber(), newDoc.getDocumentNumber());
        // дата действия в коротком PDF может попасть в окно заголовка и быть ошибочно принята за дату документа.
        add(result, "amount", "Сумма", oldDoc.getAmount(), newDoc.getAmount());
        add(result, "currency", "Валюта", oldDoc.getCurrency(), newDoc.getCurrency());
        add(result, "subject", "Предмет", oldDoc.getSubject(), newDoc.getSubject());
        add(result, "validFrom", "Начало действия", oldDoc.getValidFrom(), newDoc.getValidFrom());
        add(result, "validTo", "Окончание действия", oldDoc.getValidTo(), newDoc.getValidTo());
        return result;
    }

    private void add(List<DocumentVersionComparisonResponse.MetadataChange> result, String field,
                     String label, Object before, Object after) {
        if (after != null && !Objects.equals(normalizedValue(before), normalizedValue(after))) {
            result.add(new DocumentVersionComparisonResponse.MetadataChange(field, label,
                    normalizedValue(before), normalizedValue(after)));
        }
    }

    private String normalizedValue(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof BigDecimal number) {
            return number.stripTrailingZeros().toPlainString();
        }
        return value.toString().replace('\u00ad', '-').replace('\u00a0', ' ')
                .replaceAll("\\s+", " ").trim();
    }

    private DocumentVersionComparisonResponse.RiskSummary risk(Long documentId, DocumentVersion version) {
        if (version.getFile() == null || version.getFile().getId() == null) {
            return null;
        }
        return risks.findFirstByDocumentIdAndSourceFileIdOrderByAnalyzedAtDescIdDesc(
                        documentId, version.getFile().getId())
                .map(this::toRiskSummary).orElse(null);
    }

    private DocumentVersionComparisonResponse.RiskSummary toRiskSummary(ContractRiskAnalysis analysis) {
        return new DocumentVersionComparisonResponse.RiskSummary(analysis.getRiskLevel(),
                analysis.getRiskScore(), analysis.getFindings().size());
    }
}
