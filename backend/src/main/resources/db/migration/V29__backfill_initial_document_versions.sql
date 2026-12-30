-- документы, загруженные после старой миграции версий, получают исходную запись без изменения PDF.
INSERT INTO document_versions (document_id, file_id, version_number, created_by_user_id, change_note, created_at)
SELECT d.id, d.file_id, 1, d.created_by, 'Исходная версия', COALESCE(d.created_at, CURRENT_TIMESTAMP(6))
FROM documents d
LEFT JOIN document_versions v ON v.document_id = d.id
WHERE d.file_id IS NOT NULL AND v.id IS NULL;
