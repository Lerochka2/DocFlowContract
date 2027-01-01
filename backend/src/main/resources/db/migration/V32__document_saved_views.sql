CREATE TABLE document_saved_views (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    name VARCHAR(80) NOT NULL,
    search_query VARCHAR(120) NULL,
    document_type VARCHAR(50) NULL,
    document_status VARCHAR(50) NULL,
    expiration_status VARCHAR(50) NULL,
    CONSTRAINT fk_document_saved_views_user FOREIGN KEY (user_id)
        REFERENCES users(id) ON DELETE CASCADE,
    INDEX idx_document_saved_views_user (user_id, name, id)
);
