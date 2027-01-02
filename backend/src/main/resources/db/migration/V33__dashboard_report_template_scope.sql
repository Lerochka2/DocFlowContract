ALTER TABLE dashboard_report_templates
    ADD COLUMN filter_type VARCHAR(40) NOT NULL DEFAULT '',
    ADD COLUMN filter_status VARCHAR(40) NOT NULL DEFAULT '',
    ADD COLUMN filter_expiration_status VARCHAR(40) NOT NULL DEFAULT '',
    ADD COLUMN activity_days INT NOT NULL DEFAULT 90;
