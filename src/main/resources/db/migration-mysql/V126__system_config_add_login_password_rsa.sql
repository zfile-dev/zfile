INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'loginPasswordRsaPublicKey', '登录密码传输 RSA 公钥', ''
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'loginPasswordRsaPublicKey');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'loginPasswordRsaPrivateKey', '登录密码传输 RSA 私钥', ''
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'loginPasswordRsaPrivateKey');
