CREATE TABLE document_batches (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    created_by BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    INDEX idx_document_batches_owner (created_by, id)
);

CREATE TABLE document_batch_items (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    batch_id BIGINT NOT NULL,
    item_order INT NOT NULL,
    original_name VARCHAR(255) NOT NULL,
    document_id BIGINT NULL,
    status VARCHAR(24) NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    next_attempt_at DATETIME(6) NULL,
    lease_until DATETIME(6) NULL,
    lease_token VARCHAR(36) NULL,
    message VARCHAR(255) NULL,
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_document_batch_items_batch FOREIGN KEY (batch_id)
        REFERENCES document_batches(id) ON DELETE CASCADE,
    CONSTRAINT fk_document_batch_items_document FOREIGN KEY (document_id)
        REFERENCES documents(id) ON DELETE SET NULL,
    UNIQUE KEY uq_document_batch_item_order (batch_id, item_order),
    INDEX idx_document_batch_claim (status, next_attempt_at, lease_until, id)
);
