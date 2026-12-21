package by.bsuir.docflow.docflow_backend.documents.dto.version;

import by.bsuir.docflow.docflow_backend.documents.service.VersionTextDiffer;

import java.util.List;

/** передаёт изменения между двумя версиями и подсказки для проверки реквизитов. */
public record DocumentVersionComparisonResponse(
        Long oldVersionId,
        Long newVersionId,
        boolean oldOcrUsed,
        boolean newOcrUsed,
        List<VersionTextDiffer.Change> changes,
        List<MetadataChange> metadataChanges,
        RiskSummary oldRisk,
        RiskSummary newRisk
) {
    public record MetadataChange(String field, String label, String oldValue, String newValue) {}
    public record RiskSummary(String level, Integer score, int findingsCount) {}
}
