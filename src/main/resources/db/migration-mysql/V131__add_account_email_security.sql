INSERT INTO `system_config` (`name`, `title`, `value`)
VALUES ('passwordResetEnabled', '是否允许用户通过邮箱找回密码', 'false');

INSERT INTO `mail_template` (`type`, `subject`, `html_content`, `text_content`)
VALUES ('EMAIL_BIND_CODE', '{{siteName}} 邮箱绑定验证码',
        '<!doctype html><html lang="zh-CN"><head><meta charset="UTF-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>邮箱绑定验证码</title></head><body style="margin:0;padding:0;background:#f4f6f8;color:#333;font-family:-apple-system,BlinkMacSystemFont,''Segoe UI'',Roboto,''Helvetica Neue'',Arial,sans-serif"><table role="presentation" width="100%" cellspacing="0" cellpadding="0" border="0" style="width:100%;background:#f4f6f8"><tr><td align="center" style="padding:40px 20px"><table role="presentation" width="560" cellspacing="0" cellpadding="0" border="0" style="width:100%;max-width:560px;background:#fff;border-radius:8px;overflow:hidden;box-shadow:0 4px 12px rgba(0,0,0,.05);text-align:left"><tr><td style="padding:24px 32px;border-bottom:1px solid #eee"><h2 style="margin:0;color:#111827;font-size:22px">{{siteName}}</h2></td></tr><tr><td style="padding:32px"><p style="margin:0 0 16px;color:#4b5563;font-size:16px;line-height:1.6">您好，</p><p style="margin:0 0 24px;color:#4b5563;font-size:15px;line-height:1.6">您正在绑定或更换账号邮箱，请使用以下验证码完成验证：</p><div style="margin-bottom:24px;padding:20px;text-align:center;background:#f3f4f6;border:1px dashed #d1d5db;border-radius:6px"><span style="margin-left:8px;color:#2563eb;font-size:32px;font-weight:700;letter-spacing:8px">{{code}}</span></div><p style="margin:0;color:#6b7280;font-size:14px;line-height:1.5">验证码将在 <strong>{{expireMinutes}}</strong> 分钟后失效。请勿将验证码泄露给他人。</p></td></tr><tr><td style="padding:20px 32px;background:#f9fafb;border-top:1px solid #eee"><p style="margin:0;color:#9ca3af;font-size:12px;line-height:1.5">如非本人操作，请立即检查账号安全并忽略此邮件。</p></td></tr></table></td></tr></table></body></html>',
        '{{siteName}} 邮箱绑定验证码：{{code}}。验证码将在 {{expireMinutes}} 分钟后失效，请勿泄露。如非本人操作，请检查账号安全并忽略此邮件。'),
       ('PASSWORD_RESET_CODE', '{{siteName}} 密码重置验证码',
        '<!doctype html><html lang="zh-CN"><head><meta charset="UTF-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>密码重置验证码</title></head><body style="margin:0;padding:0;background:#f4f6f8;color:#333;font-family:-apple-system,BlinkMacSystemFont,''Segoe UI'',Roboto,''Helvetica Neue'',Arial,sans-serif"><table role="presentation" width="100%" cellspacing="0" cellpadding="0" border="0" style="width:100%;background:#f4f6f8"><tr><td align="center" style="padding:40px 20px"><table role="presentation" width="560" cellspacing="0" cellpadding="0" border="0" style="width:100%;max-width:560px;background:#fff;border-radius:8px;overflow:hidden;box-shadow:0 4px 12px rgba(0,0,0,.05);text-align:left"><tr><td style="padding:24px 32px;border-bottom:1px solid #eee"><h2 style="margin:0;color:#111827;font-size:22px">{{siteName}}</h2></td></tr><tr><td style="padding:32px"><p style="margin:0 0 16px;color:#4b5563;font-size:16px;line-height:1.6">您好，</p><p style="margin:0 0 24px;color:#4b5563;font-size:15px;line-height:1.6">我们收到了重置账号密码的请求，请使用以下验证码继续操作：</p><div style="margin-bottom:24px;padding:20px;text-align:center;background:#f3f4f6;border:1px dashed #d1d5db;border-radius:6px"><span style="margin-left:8px;color:#dc2626;font-size:32px;font-weight:700;letter-spacing:8px">{{code}}</span></div><p style="margin:0;color:#6b7280;font-size:14px;line-height:1.5">验证码将在 <strong>{{expireMinutes}}</strong> 分钟后失效。请勿将验证码泄露给他人。</p></td></tr><tr><td style="padding:20px 32px;background:#f9fafb;border-top:1px solid #eee"><p style="margin:0;color:#9ca3af;font-size:12px;line-height:1.5">如非本人操作，说明可能有人正在尝试访问您的账号，请忽略此邮件并检查账号安全。</p></td></tr></table></td></tr></table></body></html>',
        '{{siteName}} 密码重置验证码：{{code}}。验证码将在 {{expireMinutes}} 分钟后失效，请勿泄露。如非本人操作，请忽略此邮件并检查账号安全。');

CREATE TABLE `account_email_code`
(
    `id`            INT AUTO_INCREMENT PRIMARY KEY,
    `purpose`       VARCHAR(32)  NOT NULL COMMENT 'BIND_EMAIL/RESET_PASSWORD',
    `user_id`       INT          NOT NULL COMMENT '用户 ID',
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
    UNIQUE KEY `uk_account_email_code_purpose_user` (`purpose`, `user_id`),
    UNIQUE KEY `uk_account_email_code_token` (`request_token`),
    KEY `idx_account_email_code_ip_time` (`request_ip`, `last_send_at`)
) COMMENT = '账号邮箱安全验证码';
