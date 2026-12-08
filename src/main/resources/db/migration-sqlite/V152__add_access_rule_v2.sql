CREATE TABLE access_rule_policy
(
    id                  INTEGER PRIMARY KEY AUTOINCREMENT,
    storage_id          INTEGER NOT NULL,
    capability          VARCHAR(32) NOT NULL,
    apply_to_rename     BOOLEAN NOT NULL DEFAULT TRUE,
    version             INTEGER NOT NULL DEFAULT 0,
    create_time         DATETIME,
    update_time         DATETIME
);

CREATE UNIQUE INDEX uk_access_rule_policy_storage_capability
    ON access_rule_policy(storage_id, capability);

CREATE TABLE access_rule_item
(
    id                  INTEGER PRIMARY KEY AUTOINCREMENT,
    policy_id           INTEGER NOT NULL,
    rule_kind           VARCHAR(32) NOT NULL,
    decision            VARCHAR(16),
    expression          VARCHAR(1024),
    object_type         VARCHAR(16) NOT NULL DEFAULT 'ALL',
    path_match_type     VARCHAR(16),
    scope_type          VARCHAR(16) NOT NULL,
    enabled             BOOLEAN NOT NULL DEFAULT TRUE,
    priority            INTEGER NOT NULL DEFAULT 0,
    remark              TEXT,
    create_time         DATETIME,
    update_time         DATETIME
);

CREATE INDEX idx_access_rule_item_policy_enabled
    ON access_rule_item(policy_id, enabled);

CREATE TABLE access_rule_item_user
(
    id                  INTEGER PRIMARY KEY AUTOINCREMENT,
    rule_item_id        INTEGER NOT NULL,
    user_id             INTEGER NOT NULL,
    create_time         DATETIME
);

CREATE UNIQUE INDEX uk_access_rule_item_user
    ON access_rule_item_user(rule_item_id, user_id);
CREATE INDEX idx_access_rule_item_user_user
    ON access_rule_item_user(user_id, rule_item_id);

CREATE TABLE access_rule_policy_user_setting
(
    id                  INTEGER PRIMARY KEY AUTOINCREMENT,
    policy_id           INTEGER NOT NULL,
    user_id             INTEGER NOT NULL,
    apply_to_rename     BOOLEAN NOT NULL,
    create_time         DATETIME,
    update_time         DATETIME
);

CREATE UNIQUE INDEX uk_access_rule_policy_user_setting
    ON access_rule_policy_user_setting(policy_id, user_id);
CREATE INDEX idx_access_rule_policy_user_setting_user
    ON access_rule_policy_user_setting(user_id, policy_id);

INSERT INTO system_config (`name`, title, `value`)
VALUES ('legacyAccessRulesHidden', '隐藏旧版规则入口', 'false');
