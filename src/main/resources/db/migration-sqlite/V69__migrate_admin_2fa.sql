-- 将管理员的 2FA 配置迁移到 user_2fa 表
INSERT INTO user_2fa (user_id, secret, enabled, created_at)
SELECT 1, sc.value, 1, datetime('now')
FROM system_config sc
WHERE sc.name = 'loginVerifySecret'
  AND sc.value IS NOT NULL
  AND sc.value != ''
  AND EXISTS (SELECT 1 FROM system_config WHERE name = 'adminTwoFactorVerify' AND value = 'true');
