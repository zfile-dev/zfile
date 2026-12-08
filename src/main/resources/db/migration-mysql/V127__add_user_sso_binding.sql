ALTER TABLE `sso_config`
    ADD COLUMN `protocol_type` VARCHAR(16) NULL COMMENT '认证协议: OIDC/OAUTH2' AFTER `scope`,
    ADD COLUMN `issuer` VARCHAR(1000) NULL COMMENT 'OIDC Issuer' AFTER `protocol_type`,
    ADD COLUMN `discovery_url` VARCHAR(1000) NULL COMMENT 'OIDC Discovery 地址' AFTER `issuer`,
    ADD COLUMN `jwks_url` VARCHAR(1000) NULL COMMENT 'OIDC JWK Set 地址' AFTER `discovery_url`,
    ADD COLUMN `subject_field` VARCHAR(255) NULL COMMENT 'OAuth2 外部账号唯一 ID 字段' AFTER `jwks_url`,
    ADD COLUMN `display_name_field` VARCHAR(255) NULL COMMENT '外部显示名称字段' AFTER `subject_field`,
    ADD COLUMN `username_field` VARCHAR(255) NULL COMMENT '外部用户名字段' AFTER `display_name_field`,
    ADD COLUMN `email_field` VARCHAR(255) NULL COMMENT '外部邮箱字段' AFTER `username_field`,
    ADD COLUMN `avatar_field` VARCHAR(255) NULL COMMENT '外部头像字段' AFTER `email_field`,
    ADD COLUMN `unbound_policy` VARCHAR(16) NOT NULL DEFAULT 'BIND_ONLY' COMMENT '未绑定账号处理策略' AFTER `avatar_field`,
    ADD COLUMN `identity_config_confirmed` BIT NOT NULL DEFAULT 0 COMMENT '身份配置是否已确认' AFTER `unbound_policy`;

UPDATE `sso_config`
SET `subject_field` = `binding_field`
WHERE `subject_field` IS NULL;

CREATE TABLE IF NOT EXISTS `user_sso_binding`
(
    `id`                INT AUTO_INCREMENT PRIMARY KEY COMMENT '主键 ID',
    `user_id`           INT           NOT NULL COMMENT 'ZFile 用户 ID',
    `sso_config_id`     INT           NOT NULL COMMENT 'SSO 配置 ID',
    `issuer`            VARCHAR(1000) NULL COMMENT 'OIDC 已验证 Issuer',
    `subject`           VARCHAR(512)  NOT NULL COMMENT '外部账号稳定唯一 ID',
    `external_username` VARCHAR(255)  NULL COMMENT '外部用户名，仅展示',
    `external_email`    VARCHAR(255)  NULL COMMENT '外部邮箱，仅展示',
    `display_name`      VARCHAR(255)  NULL COMMENT '外部显示名称',
    `avatar`            VARCHAR(2048) NULL COMMENT '外部头像地址',
    `created_at`        DATETIME      NOT NULL COMMENT '绑定时间',
    `updated_at`        DATETIME      NOT NULL COMMENT '更新时间',
    `last_login_at`     DATETIME      NULL COMMENT '最近登录时间',
    UNIQUE KEY `uk_user_sso_binding_config_subject` (`sso_config_id`, `subject`),
    UNIQUE KEY `uk_user_sso_binding_user_config` (`user_id`, `sso_config_id`),
    KEY `idx_user_sso_binding_user_id` (`user_id`)
) DEFAULT CHARSET = utf8mb4
    COMMENT = '用户 SSO 外部账号绑定表';
