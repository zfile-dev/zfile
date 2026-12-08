INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'trustedProxyCidrs', '可信代理 IP/CIDR', CONCAT('0.0.0.0/0', CHAR(10), '::/0')
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'trustedProxyCidrs');

UPDATE system_config
SET `value` = CONCAT(
    'CF-Connecting-IP', CHAR(10),
    'EO-Connecting-IP', CHAR(10),
    'True-Client-IP', CHAR(10),
    'X-Forwarded-For', CHAR(10),
    'X-Real-IP', CHAR(10),
    'Proxy-Client-IP', CHAR(10),
    'WL-Proxy-Client-IP', CHAR(10),
    'HTTP_CLIENT_IP', CHAR(10),
    'HTTP_X_FORWARDED_FOR'
)
WHERE `name` = 'customClientIpHeaders'
  AND REPLACE(`value`, CHAR(13), '') = CONCAT(
      'CF-Connecting-IP', CHAR(10), 'EO-Connecting-IP', CHAR(10), 'True-Client-IP'
  );
