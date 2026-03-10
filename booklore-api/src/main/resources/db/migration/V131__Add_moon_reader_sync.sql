CREATE TABLE IF NOT EXISTS moon_reader_settings (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY,
    sync_enabled     BOOLEAN NOT NULL DEFAULT FALSE,
    moon_reader_path VARCHAR(1000),
    last_sync_time   TIMESTAMP NULL,
    booklore_user_id BIGINT NOT NULL,
    created_at       TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at       TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    two_way_sync_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    annotation_sync_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT fk_mr_booklore_user FOREIGN KEY (booklore_user_id) REFERENCES users(id),
    CONSTRAINT uq_mr_booklore_user UNIQUE (booklore_user_id)
);

ALTER TABLE moon_reader_settings
    ADD COLUMN IF NOT EXISTS annotation_sync_enabled BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE user_book_progress
    ADD COLUMN IF NOT EXISTS moonreader_progress_percent FLOAT,
    ADD COLUMN IF NOT EXISTS moonreader_last_sync_time   TIMESTAMP;

ALTER TABLE user_permissions
    ADD COLUMN IF NOT EXISTS permission_sync_moonreader BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE user_permissions
SET permission_sync_moonreader = TRUE
WHERE permission_admin = TRUE;
