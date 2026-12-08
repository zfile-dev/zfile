ALTER TABLE sso_config ADD COLUMN protocol_type varchar(16) null;
ALTER TABLE sso_config ADD COLUMN issuer varchar(1000) null;
ALTER TABLE sso_config ADD COLUMN discovery_url varchar(1000) null;
ALTER TABLE sso_config ADD COLUMN jwks_url varchar(1000) null;
ALTER TABLE sso_config ADD COLUMN subject_field varchar(255) null;
ALTER TABLE sso_config ADD COLUMN display_name_field varchar(255) null;
ALTER TABLE sso_config ADD COLUMN username_field varchar(255) null;
ALTER TABLE sso_config ADD COLUMN email_field varchar(255) null;
ALTER TABLE sso_config ADD COLUMN avatar_field varchar(255) null;
ALTER TABLE sso_config ADD COLUMN unbound_policy varchar(16) not null default 'BIND_ONLY';
ALTER TABLE sso_config ADD COLUMN identity_config_confirmed bit not null default 0;

UPDATE sso_config
SET subject_field = binding_field
WHERE subject_field IS NULL;

CREATE TABLE IF NOT EXISTS user_sso_binding
(
    id                integer primary key autoincrement,
    user_id           integer       not null,
    sso_config_id     integer       not null,
    issuer            varchar(1000) null,
    subject           varchar(512)  not null,
    external_username varchar(255)  null,
    external_email    varchar(255)  null,
    display_name      varchar(255)  null,
    avatar            varchar(2048) null,
    created_at        datetime      not null,
    updated_at        datetime      not null,
    last_login_at     datetime      null
);

CREATE UNIQUE INDEX uk_user_sso_binding_config_subject
    ON user_sso_binding(sso_config_id, subject);
CREATE UNIQUE INDEX uk_user_sso_binding_user_config
    ON user_sso_binding(user_id, sso_config_id);
CREATE INDEX idx_user_sso_binding_user_id
    ON user_sso_binding(user_id);
