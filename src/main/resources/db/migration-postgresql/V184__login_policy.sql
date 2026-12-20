INSERT INTO system_config (name, title, value)
VALUES ('passwordLoginEnable', '是否允许本地密码登录', 'true');

ALTER TABLE "user" ADD COLUMN login_policy VARCHAR(1024) NOT NULL DEFAULT 'inherit';
ALTER TABLE sso_config ADD COLUMN default_login_policy VARCHAR(1024) NOT NULL DEFAULT 'inherit';
ALTER TABLE sso_config ADD COLUMN sync_login_policy VARCHAR(1024) NOT NULL DEFAULT 'inherit';
