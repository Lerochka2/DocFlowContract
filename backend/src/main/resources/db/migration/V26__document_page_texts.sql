CREATE TABLE document_page_texts (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    document_id BIGINT NOT NULL,
    source_file_id BIGINT NOT NULL,
    page_number INT NOT NULL,
    page_text LONGTEXT NOT NULL,
    CONSTRAINT fk_document_page_texts_document FOREIGN KEY (document_id)
        REFERENCES documents(id) ON DELETE CASCADE,
    CONSTRAINT fk_document_page_texts_source_file FOREIGN KEY (source_file_id)
        REFERENCES stored_files(id) ON DELETE CASCADE,
    CONSTRAINT uq_document_page_text_file_page UNIQUE (document_id, source_file_id, page_number),
    INDEX idx_document_page_text_file (document_id, source_file_id, page_number)
);
