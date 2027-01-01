CREATE TABLE user_profile_details (
    user_id BIGINT NOT NULL PRIMARY KEY,
    phone VARCHAR(40) NULL,
    position VARCHAR(255) NULL,
    department VARCHAR(255) NULL,
    contact_email VARCHAR(255) NULL,
    photo_content_type VARCHAR(32) NULL,
    photo_bytes MEDIUMBLOB NULL,
    CONSTRAINT fk_user_profile_details_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);

ALTER TABLE user_reminders
    ADD COLUMN due_date DATE NULL,
    ADD COLUMN assignee VARCHAR(255) NULL,
    ADD COLUMN completed BOOLEAN NOT NULL DEFAULT FALSE;
