package by.bsuir.docflow.docflow_backend.intelligence.dto;

import by.bsuir.docflow.docflow_backend.intelligence.dto.AiRiskFindingResponse;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** передаёт сохранённый результат анализа рисков договора. */
public class ContractRiskAnalysisResponse {

    private Long analysisId;

    private Long sourceFileId;

    private String riskLevel;

    private Integer riskScore;

    private Integer riskCount;

    private List<AiRiskFindingResponse> risks =
            new ArrayList<>();

    private String summary;

    private String analyzerVersion;

    private LocalDateTime analyzedAt;

    public ContractRiskAnalysisResponse() {
    }

    public Long getAnalysisId() {
        return analysisId;
    }

    public void setAnalysisId(
            Long analysisId
    ) {
        this.analysisId = analysisId;
    }

    public Long getSourceFileId() {
        return sourceFileId;
    }

    public void setSourceFileId(Long sourceFileId) {
        this.sourceFileId = sourceFileId;
    }

    public String getRiskLevel() {
        return riskLevel;
    }

    public void setRiskLevel(
            String riskLevel
    ) {
        this.riskLevel = riskLevel;
    }

    public Integer getRiskScore() {
        return riskScore;
    }

    public void setRiskScore(
            Integer riskScore
    ) {
        this.riskScore = riskScore;
    }

    public Integer getRiskCount() {
        return riskCount;
    }

    public void setRiskCount(
            Integer riskCount
    ) {
        this.riskCount = riskCount;
    }

    public List<AiRiskFindingResponse> getRisks() {
        return risks;
    }

    public void setRisks(
            List<AiRiskFindingResponse> risks
    ) {
        this.risks =
                risks != null
                        ? risks
                        : new ArrayList<>();
    }

    public String getSummary() {
        return summary;
    }

    public void setSummary(
            String summary
    ) {
        this.summary = summary;
    }

    public String getAnalyzerVersion() {
        return analyzerVersion;
    }

    public void setAnalyzerVersion(
            String analyzerVersion
    ) {
        this.analyzerVersion = analyzerVersion;
    }

    public LocalDateTime getAnalyzedAt() {
        return analyzedAt;
    }

    public void setAnalyzedAt(
            LocalDateTime analyzedAt
    ) {
        this.analyzedAt = analyzedAt;
    }
}
