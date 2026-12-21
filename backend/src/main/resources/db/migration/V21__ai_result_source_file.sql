ALTER TABLE ai_processing_results
    ADD COLUMN source_file_id BIGINT NULL AFTER document_id;

-- до этой версии повторная отправка не сохраняла новый результат AI; старые записи относятся к исходному PDF.
UPDATE ai_processing_results ai
JOIN document_versions dv
    ON dv.document_id = ai.document_id AND dv.version_number = 1
SET ai.source_file_id = dv.file_id
WHERE ai.source_file_id IS NULL;

CREATE INDEX idx_ai_processing_document_file
    ON ai_processing_results (document_id, source_file_id, id);
