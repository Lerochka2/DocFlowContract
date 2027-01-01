ALTER TABLE document_comments
    ADD COLUMN parent_comment_id BIGINT NULL,
    ADD COLUMN page_number INT NULL,
    ADD CONSTRAINT fk_document_comments_parent FOREIGN KEY (parent_comment_id) REFERENCES document_comments(id);

CREATE INDEX idx_document_comments_parent ON document_comments(parent_comment_id);
