INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'shareExpireOptions', '分享有效期可选项', '[-1, 10080, 43200, -2]' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'shareExpireOptions');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'shareExpireDefault', '默认分享有效期', '10080' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'shareExpireDefault');
