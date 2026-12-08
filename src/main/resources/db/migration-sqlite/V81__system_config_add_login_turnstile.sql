INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'loginTurnstileEnable', '是否启用登录 Turnstile 校验', 'false'
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'loginTurnstileEnable');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'loginTurnstileSiteKey', '登录 Turnstile Site Key', ''
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'loginTurnstileSiteKey');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'loginTurnstileSecretKey', '登录 Turnstile Secret Key', ''
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'loginTurnstileSecretKey');
