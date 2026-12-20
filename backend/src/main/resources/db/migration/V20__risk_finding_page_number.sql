ALTER TABLE contract_risk_findings
    ADD COLUMN page_number INT NULL;

ALTER TABLE contract_risk_analyses
    ADD COLUMN source_file_id BIGINT NULL;

-- для документов с одной редакцией исходный PDF однозначно известен.
UPDATE contract_risk_analyses AS analysis
JOIN documents AS document ON document.id = analysis.document_id
JOIN (
    SELECT document_id
    FROM document_versions
    GROUP BY document_id
    HAVING COUNT(*) = 1
) AS single_version ON single_version.document_id = analysis.document_id
SET analysis.source_file_id = document.file_id;

CREATE INDEX idx_contract_risk_analyses_document_source
    ON contract_risk_analyses (document_id, source_file_id, analyzed_at);
