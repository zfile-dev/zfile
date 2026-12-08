ALTER TABLE `user`
    ADD COLUMN `email` VARCHAR(320) NULL COMMENT '用户邮箱' AFTER `nickname`,
    ADD COLUMN `email_verified` BIT NOT NULL DEFAULT 0 COMMENT '邮箱是否已验证' AFTER `email`;

CREATE UNIQUE INDEX `uk_user_username` ON `user` (`username`);
CREATE UNIQUE INDEX `uk_user_email` ON `user` (`email`);

CREATE TABLE IF NOT EXISTS `mail_config`
(
    `id`                    INT PRIMARY KEY,
    `host`                  VARCHAR(255) NULL COMMENT 'SMTP 主机',
    `port`                  INT          NULL COMMENT 'SMTP 端口',
    `username`              VARCHAR(320) NULL COMMENT 'SMTP 用户名',
    `password`              TEXT         NULL COMMENT 'SMTP 密码',
    `from_address`          VARCHAR(320) NULL COMMENT '发件邮箱',
    `from_name`             VARCHAR(255) NULL COMMENT '发件人名称',
    `security_mode`         VARCHAR(16)  NOT NULL DEFAULT 'STARTTLS' COMMENT 'NONE/STARTTLS/SSL_TLS',
    `connection_timeout_ms` INT          NOT NULL DEFAULT 5000 COMMENT '连接超时毫秒',
    `read_timeout_ms`       INT          NOT NULL DEFAULT 10000 COMMENT '读取超时毫秒',
    `write_timeout_ms`      INT          NOT NULL DEFAULT 10000 COMMENT '写入超时毫秒',
    `update_time`           DATETIME     NULL COMMENT '更新时间'
) COMMENT = '邮件服务配置';

INSERT INTO `mail_config` (`id`) VALUES (1);

CREATE TABLE IF NOT EXISTS `mail_template`
(
    `id`          INT AUTO_INCREMENT PRIMARY KEY,
    `type`        VARCHAR(32) NOT NULL COMMENT '模板类型',
    `subject`     VARCHAR(255) NOT NULL COMMENT '邮件标题',
    `html_content` LONGTEXT    NOT NULL COMMENT 'HTML 正文',
    `text_content` TEXT        NULL COMMENT '纯文本正文',
    `update_time` DATETIME     NULL COMMENT '更新时间',
    UNIQUE KEY `uk_mail_template_type` (`type`)
) COMMENT = '邮件模板';

INSERT INTO `mail_template` (`type`, `subject`, `html_content`, `text_content`)
VALUES ('REGISTER_CODE', '{{siteName}} 注册验证码',
        '<!doctype html><html lang="zh-CN"><head><meta charset="UTF-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>注册验证码</title></head><body style="margin:0;padding:0;background:#f4f6f8;color:#333;font-family:-apple-system,BlinkMacSystemFont,''Segoe UI'',Roboto,''Helvetica Neue'',Arial,sans-serif;-webkit-font-smoothing:antialiased"><table role="presentation" width="100%" cellspacing="0" cellpadding="0" border="0" style="width:100%;background:#f4f6f8"><tr><td align="center" style="padding:40px 20px"><table role="presentation" width="560" cellspacing="0" cellpadding="0" border="0" style="width:100%;max-width:560px;background:#fff;border-radius:8px;overflow:hidden;box-shadow:0 4px 12px rgba(0,0,0,.05);text-align:left"><tr><td style="padding:24px 32px;border-bottom:1px solid #eee"><h2 style="margin:0;color:#111827;font-size:22px">{{siteName}}</h2></td></tr><tr><td style="padding:32px"><p style="margin:0 0 16px;color:#4b5563;font-size:16px;line-height:1.6">您好，</p><p style="margin:0 0 24px;color:#4b5563;font-size:15px;line-height:1.6">感谢您注册。您的注册验证码为：</p><div style="margin-bottom:24px;padding:20px;text-align:center;background:#f3f4f6;border:1px dashed #d1d5db;border-radius:6px"><span style="margin-left:8px;color:#2563eb;font-size:32px;font-weight:700;letter-spacing:8px">{{code}}</span></div><p style="margin:0;color:#6b7280;font-size:14px;line-height:1.5">验证码将在 <strong>{{expireMinutes}}</strong> 分钟后失效。请勿将验证码泄露给他人。</p></td></tr><tr><td style="padding:20px 32px;background:#f9fafb;border-top:1px solid #eee"><p style="margin:0;color:#9ca3af;font-size:12px;line-height:1.5">如非本人操作，说明有人误输入了您的邮箱，请直接忽略此邮件，您的账号非常安全。</p></td></tr></table></td></tr></table></body></html>',
        '{{siteName}} 注册验证码：{{code}}。验证码将在 {{expireMinutes}} 分钟后失效。如非本人操作，请忽略此邮件。');

CREATE TABLE IF NOT EXISTS `registration_email_code`
(
    `id`            INT AUTO_INCREMENT PRIMARY KEY,
    `email`         VARCHAR(320) NOT NULL COMMENT '标准化邮箱',
    `request_token` VARCHAR(64)  NOT NULL COMMENT '本次发送标识',
    `code_hash`     VARCHAR(128) NOT NULL COMMENT '验证码摘要',
    `code_salt`     VARCHAR(64)  NOT NULL COMMENT '验证码盐值',
    `status`        VARCHAR(16)  NOT NULL COMMENT 'PENDING/ACTIVE/CONSUMED/INVALID',
    `expires_at`    DATETIME     NOT NULL COMMENT '过期时间',
    `attempt_count` INT          NOT NULL DEFAULT 0 COMMENT '错误尝试次数',
    `request_ip`    VARCHAR(64)  NULL COMMENT '请求 IP',
    `last_send_at`  DATETIME     NOT NULL COMMENT '最近发送时间',
    `consumed_at`   DATETIME     NULL COMMENT '消费时间',
    UNIQUE KEY `uk_registration_email_code_email` (`email`),
    UNIQUE KEY `uk_registration_email_code_token` (`request_token`),
    KEY `idx_registration_email_code_ip_time` (`request_ip`, `last_send_at`)
) COMMENT = '注册邮箱验证码';

CREATE TABLE IF NOT EXISTS `registration_invite_batch`
(
    `id`                 INT AUTO_INCREMENT PRIMARY KEY,
    `name`               VARCHAR(128) NOT NULL COMMENT '批次名称',
    `remark`             VARCHAR(500) NULL COMMENT '备注',
    `max_uses_per_code`  INT          NOT NULL DEFAULT 1 COMMENT '单码最大使用次数',
    `expires_at`         DATETIME     NULL COMMENT '过期时间',
    `enabled`            BIT          NOT NULL DEFAULT 1 COMMENT '是否启用',
    `created_by`         INT          NULL COMMENT '创建管理员 ID',
    `create_time`        DATETIME     NOT NULL COMMENT '创建时间',
    `update_time`        DATETIME     NULL COMMENT '更新时间'
) COMMENT = '注册邀请码批次';

CREATE TABLE IF NOT EXISTS `registration_invite_code`
(
    `id`           INT AUTO_INCREMENT PRIMARY KEY,
    `batch_id`     INT         NOT NULL COMMENT '批次 ID',
    `code`         VARCHAR(64) NULL COMMENT '邀请码明文',
    `code_hash`    CHAR(64)    NOT NULL COMMENT '邀请码 SHA-256 摘要',
    `masked_code`  VARCHAR(32) NOT NULL COMMENT '邀请码掩码',
    `used_count`   INT         NOT NULL DEFAULT 0 COMMENT '已使用次数',
    `revoked`      BIT         NOT NULL DEFAULT 0 COMMENT '是否撤销',
    `last_used_at` DATETIME    NULL COMMENT '最近使用时间',
    UNIQUE KEY `uk_registration_invite_code_hash` (`code_hash`),
    KEY `idx_registration_invite_code_batch` (`batch_id`)
) COMMENT = '注册邀请码';

CREATE TABLE IF NOT EXISTS `registration_invite_usage`
(
    `id`             INT AUTO_INCREMENT PRIMARY KEY,
    `invite_code_id` INT          NOT NULL COMMENT '邀请码 ID',
    `user_id`        INT          NOT NULL COMMENT '注册用户 ID',
    `email`          VARCHAR(320) NULL COMMENT '注册邮箱快照',
    `request_ip`     VARCHAR(64)  NULL COMMENT '注册 IP',
    `used_at`        DATETIME     NOT NULL COMMENT '使用时间',
    UNIQUE KEY `uk_registration_invite_usage_user` (`user_id`),
    KEY `idx_registration_invite_usage_code` (`invite_code_id`)
) COMMENT = '邀请码使用记录';

INSERT INTO `system_config` (`name`, `title`, `value`)
VALUES ('registrationEnabled', '是否允许用户自主注册', 'false'),
       ('registrationEmailVerificationEnabled', '注册是否需要邮箱验证', 'false'),
       ('registrationInviteRequired', '注册是否需要邀请码', 'false'),
       ('registrationImageCaptchaEnabled', '注册是否启用图片验证码', 'false'),
       ('registrationTurnstileEnabled', '注册是否启用 Cloudflare Turnstile', 'false'),
       ('registrationTurnstileSiteKey', '注册 Cloudflare Turnstile Site Key', ''),
       ('registrationTurnstileSecretKey', '注册 Cloudflare Turnstile Secret Key', ''),
       ('registrationEmailCodeExpireMinutes', '注册邮箱验证码有效期（分钟）', '10'),
       ('registrationEmailCodeResendSeconds', '注册邮箱验证码重发间隔（秒）', '60');
