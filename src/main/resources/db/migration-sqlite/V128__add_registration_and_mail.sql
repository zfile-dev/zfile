ALTER TABLE user ADD COLUMN email varchar(320) null;
ALTER TABLE user ADD COLUMN email_verified bit not null default 0;

CREATE UNIQUE INDEX uk_user_username ON user(username);
CREATE UNIQUE INDEX uk_user_email ON user(email);

CREATE TABLE IF NOT EXISTS mail_config
(
    id                    integer primary key,
    host                  varchar(255) null,
    port                  integer      null,
    username              varchar(320) null,
    password              text         null,
    from_address          varchar(320) null,
    from_name             varchar(255) null,
    security_mode         varchar(16)  not null default 'STARTTLS',
    connection_timeout_ms integer      not null default 5000,
    read_timeout_ms       integer      not null default 10000,
    write_timeout_ms      integer      not null default 10000,
    update_time           datetime     null
);

INSERT INTO mail_config (id) VALUES (1);

CREATE TABLE IF NOT EXISTS mail_template
(
    id           integer primary key autoincrement,
    type         varchar(32)  not null,
    subject      varchar(255) not null,
    html_content text         not null,
    text_content text         null,
    update_time  datetime     null
);
CREATE UNIQUE INDEX uk_mail_template_type ON mail_template(type);

INSERT INTO mail_template (type, subject, html_content, text_content)
VALUES ('REGISTER_CODE', '{{siteName}} 注册验证码',
        '<!doctype html><html lang="zh-CN"><head><meta charset="UTF-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>注册验证码</title></head><body style="margin:0;padding:0;background:#f4f6f8;color:#333;font-family:-apple-system,BlinkMacSystemFont,''Segoe UI'',Roboto,''Helvetica Neue'',Arial,sans-serif;-webkit-font-smoothing:antialiased"><table role="presentation" width="100%" cellspacing="0" cellpadding="0" border="0" style="width:100%;background:#f4f6f8"><tr><td align="center" style="padding:40px 20px"><table role="presentation" width="560" cellspacing="0" cellpadding="0" border="0" style="width:100%;max-width:560px;background:#fff;border-radius:8px;overflow:hidden;box-shadow:0 4px 12px rgba(0,0,0,.05);text-align:left"><tr><td style="padding:24px 32px;border-bottom:1px solid #eee"><h2 style="margin:0;color:#111827;font-size:22px">{{siteName}}</h2></td></tr><tr><td style="padding:32px"><p style="margin:0 0 16px;color:#4b5563;font-size:16px;line-height:1.6">您好，</p><p style="margin:0 0 24px;color:#4b5563;font-size:15px;line-height:1.6">感谢您注册。您的注册验证码为：</p><div style="margin-bottom:24px;padding:20px;text-align:center;background:#f3f4f6;border:1px dashed #d1d5db;border-radius:6px"><span style="margin-left:8px;color:#2563eb;font-size:32px;font-weight:700;letter-spacing:8px">{{code}}</span></div><p style="margin:0;color:#6b7280;font-size:14px;line-height:1.5">验证码将在 <strong>{{expireMinutes}}</strong> 分钟后失效。请勿将验证码泄露给他人。</p></td></tr><tr><td style="padding:20px 32px;background:#f9fafb;border-top:1px solid #eee"><p style="margin:0;color:#9ca3af;font-size:12px;line-height:1.5">如非本人操作，说明有人误输入了您的邮箱，请直接忽略此邮件，您的账号非常安全。</p></td></tr></table></td></tr></table></body></html>',
        '{{siteName}} 注册验证码：{{code}}。验证码将在 {{expireMinutes}} 分钟后失效。如非本人操作，请忽略此邮件。');

CREATE TABLE IF NOT EXISTS registration_email_code
(
    id            integer primary key autoincrement,
    email         varchar(320) not null,
    request_token varchar(64)  not null,
    code_hash     varchar(128) not null,
    code_salt     varchar(64)  not null,
    status        varchar(16)  not null,
    expires_at    datetime     not null,
    attempt_count integer      not null default 0,
    request_ip    varchar(64)  null,
    last_send_at  datetime     not null,
    consumed_at   datetime     null
);
CREATE UNIQUE INDEX uk_registration_email_code_email ON registration_email_code(email);
CREATE UNIQUE INDEX uk_registration_email_code_token ON registration_email_code(request_token);
CREATE INDEX idx_registration_email_code_ip_time ON registration_email_code(request_ip, last_send_at);

CREATE TABLE IF NOT EXISTS registration_invite_batch
(
    id                integer primary key autoincrement,
    name              varchar(128) not null,
    remark            varchar(500) null,
    max_uses_per_code integer      not null default 1,
    expires_at        datetime     null,
    enabled           bit          not null default 1,
    created_by        integer      null,
    create_time       datetime     not null,
    update_time       datetime     null
);

CREATE TABLE IF NOT EXISTS registration_invite_code
(
    id           integer primary key autoincrement,
    batch_id     integer     not null,
    code         varchar(64) null,
    code_hash    varchar(64) not null,
    masked_code  varchar(32) not null,
    used_count   integer     not null default 0,
    revoked      bit         not null default 0,
    last_used_at datetime    null
);
CREATE UNIQUE INDEX uk_registration_invite_code_hash ON registration_invite_code(code_hash);
CREATE INDEX idx_registration_invite_code_batch ON registration_invite_code(batch_id);

CREATE TABLE IF NOT EXISTS registration_invite_usage
(
    id             integer primary key autoincrement,
    invite_code_id integer      not null,
    user_id        integer      not null,
    email          varchar(320) null,
    request_ip     varchar(64)  null,
    used_at        datetime     not null
);
CREATE UNIQUE INDEX uk_registration_invite_usage_user ON registration_invite_usage(user_id);
CREATE INDEX idx_registration_invite_usage_code ON registration_invite_usage(invite_code_id);

INSERT INTO system_config (name, title, value)
VALUES ('registrationEnabled', '是否允许用户自主注册', 'false'),
       ('registrationEmailVerificationEnabled', '注册是否需要邮箱验证', 'false'),
       ('registrationInviteRequired', '注册是否需要邀请码', 'false'),
       ('registrationImageCaptchaEnabled', '注册是否启用图片验证码', 'false'),
       ('registrationTurnstileEnabled', '注册是否启用 Cloudflare Turnstile', 'false'),
       ('registrationTurnstileSiteKey', '注册 Cloudflare Turnstile Site Key', ''),
       ('registrationTurnstileSecretKey', '注册 Cloudflare Turnstile Secret Key', ''),
       ('registrationEmailCodeExpireMinutes', '注册邮箱验证码有效期（分钟）', '10'),
       ('registrationEmailCodeResendSeconds', '注册邮箱验证码重发间隔（秒）', '60');
