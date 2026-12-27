CREATE TABLE dashboard_report_templates (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    name VARCHAR(60) NOT NULL,
    sections VARCHAR(128) NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_dashboard_report_templates PRIMARY KEY (id),
    CONSTRAINT uq_dashboard_report_template_user_name UNIQUE (user_id, name),
    CONSTRAINT fk_dashboard_report_template_user FOREIGN KEY (user_id)
        REFERENCES users(id) ON DELETE CASCADE
);
