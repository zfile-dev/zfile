INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'passkeyEnable', '是否启用 Passkey 登录', 'false'
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'passkeyEnable');

