CREATE TABLE document_change_proposals (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    document_id BIGINT NOT NULL,
    version_id BIGINT NOT NULL,
    page_number INT NOT NULL,
    original_text TEXT NOT NULL,
    proposed_text TEXT NOT NULL,
    reason VARCHAR(1000) NOT NULL,
    status VARCHAR(20) NOT NULL,
    author_user_id BIGINT NOT NULL,
    reviewer_user_id BIGINT NULL,
    review_comment VARCHAR(1000) NULL,
    created_at DATETIME(6) NOT NULL,
    reviewed_at DATETIME(6) NULL,
    row_version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT fk_change_proposals_document FOREIGN KEY (document_id)
        REFERENCES documents (id) ON DELETE CASCADE,
    CONSTRAINT fk_change_proposals_version FOREIGN KEY (version_id)
        REFERENCES document_versions (id) ON DELETE CASCADE,
    CONSTRAINT fk_change_proposals_author FOREIGN KEY (author_user_id)
        REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_change_proposals_reviewer FOREIGN KEY (reviewer_user_id)
        REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT chk_change_proposals_page CHECK (page_number > 0),
    CONSTRAINT chk_change_proposals_status CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED'))
);

CREATE INDEX idx_change_proposals_document_created
    ON document_change_proposals (document_id, created_at, id);
