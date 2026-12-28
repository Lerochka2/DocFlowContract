package by.bsuir.docflow.docflow_backend.workflow.model;

import by.bsuir.docflow.docflow_backend.documents.model.enums.DocumentType;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/** сохраняет проверенную человеком метку для анализа ошибок и будущего обучения. */
@Entity
@Table(name = "classification_feedback")
public class ClassificationFeedback {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "document_id", nullable = false)
    private Long documentId;

    @Column(name = "source_file_id")
    private Long sourceFileId;

    @Column(name = "ai_result_id")
    private Long aiResultId;

    @Enumerated(EnumType.STRING)
    @Column(name = "predicted_type", length = 50)
    private DocumentType predictedType;

    @Enumerated(EnumType.STRING)
    @Column(name = "final_type", nullable = false, length = 50)
    private DocumentType finalType;

    @Column(name = "confidence", precision = 6, scale = 5)
    private BigDecimal confidence;

    @Column(name = "model_version", length = 100)
    private String modelVersion;

    @Column(name = "reviewer_user_id", nullable = false)
    private Long reviewerUserId;

    @Column(name = "confirmed", nullable = false)
    private boolean confirmed;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    public void prePersist() {
        if (createdAt == null) createdAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public Long getDocumentId() { return documentId; }
    public void setDocumentId(Long documentId) { this.documentId = documentId; }
    public Long getSourceFileId() { return sourceFileId; }
    public void setSourceFileId(Long sourceFileId) { this.sourceFileId = sourceFileId; }
    public Long getAiResultId() { return aiResultId; }
    public void setAiResultId(Long aiResultId) { this.aiResultId = aiResultId; }
    public DocumentType getPredictedType() { return predictedType; }
    public void setPredictedType(DocumentType predictedType) { this.predictedType = predictedType; }
    public DocumentType getFinalType() { return finalType; }
    public void setFinalType(DocumentType finalType) { this.finalType = finalType; }
    public BigDecimal getConfidence() { return confidence; }
    public void setConfidence(BigDecimal confidence) { this.confidence = confidence; }
    public String getModelVersion() { return modelVersion; }
    public void setModelVersion(String modelVersion) { this.modelVersion = modelVersion; }
    public Long getReviewerUserId() { return reviewerUserId; }
    public void setReviewerUserId(Long reviewerUserId) { this.reviewerUserId = reviewerUserId; }
    public boolean isConfirmed() { return confirmed; }
    public void setConfirmed(boolean confirmed) { this.confirmed = confirmed; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
