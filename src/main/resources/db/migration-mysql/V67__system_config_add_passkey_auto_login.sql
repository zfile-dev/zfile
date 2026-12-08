INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'passkeyAutoLogin', '登录页是否自动启用 Passkey（Conditional UI）', 'false'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'passkeyAutoLogin');

