CREATE TABLE classification_feedback (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    document_id BIGINT NOT NULL,
    source_file_id BIGINT NULL,
    ai_result_id BIGINT NULL,
    predicted_type VARCHAR(50) NULL,
    final_type VARCHAR(50) NOT NULL,
    confidence DECIMAL(6, 5) NULL,
    model_version VARCHAR(100) NULL,
    reviewer_user_id BIGINT NOT NULL,
    confirmed BOOLEAN NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_classification_feedback_document
        FOREIGN KEY (document_id) REFERENCES documents(id) ON DELETE CASCADE,
    CONSTRAINT fk_classification_feedback_ai_result
        FOREIGN KEY (ai_result_id) REFERENCES ai_processing_results(id) ON DELETE SET NULL
);

CREATE INDEX idx_classification_feedback_document
    ON classification_feedback(document_id, created_at);
CREATE INDEX idx_classification_feedback_model
    ON classification_feedback(model_version, created_at);
