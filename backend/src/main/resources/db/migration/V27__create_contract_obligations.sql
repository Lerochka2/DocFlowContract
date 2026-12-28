CREATE TABLE contract_obligations (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    contract_document_id BIGINT NOT NULL,
    source_document_id BIGINT NOT NULL,
    source_file_id BIGINT NOT NULL,
    kind VARCHAR(30) NOT NULL,
    due_date DATE NULL,
    page_number INT NOT NULL,
    excerpt VARCHAR(500) NOT NULL,
    evidence_hash VARCHAR(64) NOT NULL,
    status VARCHAR(30) NOT NULL,
    supersedes_id BIGINT NULL,
    reviewed_by BIGINT NULL,
    reviewed_at DATETIME(6) NULL,
    completed_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    CONSTRAINT fk_obligation_contract FOREIGN KEY (contract_document_id)
        REFERENCES documents(id) ON DELETE CASCADE,
    CONSTRAINT fk_obligation_source FOREIGN KEY (source_document_id)
        REFERENCES documents(id) ON DELETE CASCADE,
    CONSTRAINT fk_obligation_supersedes FOREIGN KEY (supersedes_id)
        REFERENCES contract_obligations(id) ON DELETE SET NULL,
    CONSTRAINT fk_obligation_reviewer FOREIGN KEY (reviewed_by)
        REFERENCES users(id) ON DELETE SET NULL,
    CONSTRAINT uq_obligation_evidence UNIQUE (source_document_id, source_file_id, evidence_hash),
    INDEX idx_obligation_contract (contract_document_id, status, due_date),
    INDEX idx_obligation_due (status, due_date)
);
