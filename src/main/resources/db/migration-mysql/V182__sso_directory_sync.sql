ALTER TABLE sso_config ADD COLUMN sync_departments TEXT;
ALTER TABLE sso_config ADD COLUMN sync_hour INTEGER;
ALTER TABLE sso_config ADD COLUMN sync_domain VARCHAR(255);
ALTER TABLE sso_config ADD COLUMN sync_next_at BIGINT;
ALTER TABLE sso_config ADD COLUMN sync_source VARCHAR(64);

CREATE TABLE sso_sync_history (
    run_id VARCHAR(36) PRIMARY KEY,
    config_id INTEGER NOT NULL,
    started_at BIGINT NOT NULL,
    trigger_type VARCHAR(16) NOT NULL,
    scope_label VARCHAR(512) NOT NULL,
    created_count INTEGER NOT NULL,
    bound_count INTEGER NOT NULL,
    conflict_count INTEGER NOT NULL,
    skipped_count INTEGER NOT NULL,
    failure_count INTEGER NOT NULL,
    message VARCHAR(512)
);
CREATE INDEX idx_sso_sync_config_time ON sso_sync_history (config_id, started_at);
