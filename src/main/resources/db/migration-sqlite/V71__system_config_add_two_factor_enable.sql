INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'twoFactorEnable', '是否启用双因素认证功能', 'true'
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'twoFactorEnable');
