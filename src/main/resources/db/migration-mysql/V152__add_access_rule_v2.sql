CREATE TABLE access_rule_policy
(
    id                  INT AUTO_INCREMENT PRIMARY KEY COMMENT '访问规则策略 ID',
    storage_id          INT NOT NULL COMMENT '存储源 ID',
    capability          VARCHAR(32) NOT NULL COMMENT '规则能力: VIEW, UPLOAD',
    apply_to_rename     BOOLEAN NOT NULL DEFAULT TRUE COMMENT '上传规则是否应用于重命名',
    version             INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    create_time         DATETIME NULL COMMENT '创建时间',
    update_time         DATETIME NULL COMMENT '更新时间',
    UNIQUE KEY uk_access_rule_policy_storage_capability (storage_id, capability)
) COMMENT '存储源访问规则策略';

CREATE TABLE access_rule_item
(
    id                  INT AUTO_INCREMENT PRIMARY KEY COMMENT '访问规则项 ID',
    policy_id           INT NOT NULL COMMENT '策略 ID',
    rule_kind           VARCHAR(32) NOT NULL COMMENT '规则类型',
    decision            VARCHAR(16) NULL COMMENT '裁决结果: ALLOW, DENY',
    expression          VARCHAR(1024) NULL COMMENT '路径、关键词或扩展名列表',
    object_type         VARCHAR(16) NOT NULL DEFAULT 'ALL' COMMENT '匹配对象: FILE, DIR, ALL',
    path_match_type     VARCHAR(16) NULL COMMENT '路径匹配类型: EXACT, TREE, GLOB',
    scope_type          VARCHAR(16) NOT NULL COMMENT '用户范围: ALL, USERS',
    enabled             BOOLEAN NOT NULL DEFAULT TRUE COMMENT '是否启用',
    priority            INT NOT NULL DEFAULT 0 COMMENT '同等具体度下的最终优先级',
    remark              TEXT NULL COMMENT '备注',
    create_time         DATETIME NULL COMMENT '创建时间',
    update_time         DATETIME NULL COMMENT '更新时间',
    KEY idx_access_rule_item_policy_enabled (policy_id, enabled)
) COMMENT '存储源访问规则项';

CREATE TABLE access_rule_item_user
(
    id                  INT AUTO_INCREMENT PRIMARY KEY COMMENT '规则项用户关联 ID',
    rule_item_id        INT NOT NULL COMMENT '规则项 ID',
    user_id             INT NOT NULL COMMENT '用户 ID',
    create_time         DATETIME NULL COMMENT '创建时间',
    UNIQUE KEY uk_access_rule_item_user (rule_item_id, user_id),
    KEY idx_access_rule_item_user_user (user_id, rule_item_id)
) COMMENT '访问规则项指定用户';

CREATE TABLE access_rule_policy_user_setting
(
    id                  INT AUTO_INCREMENT PRIMARY KEY COMMENT '策略用户设置 ID',
    policy_id           INT NOT NULL COMMENT '策略 ID',
    user_id             INT NOT NULL COMMENT '用户 ID',
    apply_to_rename     BOOLEAN NOT NULL COMMENT '上传规则是否应用于重命名',
    create_time         DATETIME NULL COMMENT '创建时间',
    update_time         DATETIME NULL COMMENT '更新时间',
    UNIQUE KEY uk_access_rule_policy_user_setting (policy_id, user_id),
    KEY idx_access_rule_policy_user_setting_user (user_id, policy_id)
) COMMENT '访问规则策略用户覆盖设置';

INSERT INTO system_config (`name`, title, `value`)
VALUES ('legacyAccessRulesHidden', '隐藏旧版规则入口', 'false');
