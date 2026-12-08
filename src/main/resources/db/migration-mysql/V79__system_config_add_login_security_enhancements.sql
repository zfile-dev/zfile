INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'loginCaptchaMode', '登录图片验证码模式', NULL FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'loginCaptchaMode');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'loginCaptchaFailThreshold', '登录图片验证码失败次数阈值', '3' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'loginCaptchaFailThreshold');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'loginCaptchaResetWindowMinutes', '登录图片验证码重置窗口（分钟）', '10' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'loginCaptchaResetWindowMinutes');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'loginIpLockEnabled', '是否启用 IP 登录锁定', 'false' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'loginIpLockEnabled');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'loginIpFailThreshold', 'IP 登录失败次数阈值', '5' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'loginIpFailThreshold');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'loginIpFailWindowMinutes', 'IP 登录失败统计窗口（分钟）', '10' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'loginIpFailWindowMinutes');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'loginIpLockMinutes', 'IP 登录锁定时长（分钟）', '15' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'loginIpLockMinutes');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'guestHomepageMode', '访客首页模式',
       CASE
           WHEN COALESCE((SELECT TRIM(value) FROM system_config WHERE name = 'guestIndexHtml' LIMIT 1), '') <> ''
               THEN 'customHtml'
           ELSE 'default'
       END
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'guestHomepageMode');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'guestHomepageTitle', '访客首页标题', NULL FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'guestHomepageTitle');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'guestHomepageMessage', '访客首页文本内容', NULL FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'guestHomepageMessage');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'guestHomepageShowLoginButton', '访客首页是否显示登录按钮', 'true' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'guestHomepageShowLoginButton');