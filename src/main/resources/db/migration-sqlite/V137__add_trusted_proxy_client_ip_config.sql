INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'trustedProxyCidrs', '可信代理 IP/CIDR', '0.0.0.0/0' || char(10) || '::/0'
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'trustedProxyCidrs');

UPDATE system_config
SET `value` =
    'CF-Connecting-IP' || char(10) ||
    'EO-Connecting-IP' || char(10) ||
    'True-Client-IP' || char(10) ||
    'X-Forwarded-For' || char(10) ||
    'X-Real-IP' || char(10) ||
    'Proxy-Client-IP' || char(10) ||
    'WL-Proxy-Client-IP' || char(10) ||
    'HTTP_CLIENT_IP' || char(10) ||
    'HTTP_X_FORWARDED_FOR'
WHERE `name` = 'customClientIpHeaders'
  AND replace(`value`, char(13), '') =
      'CF-Connecting-IP' || char(10) || 'EO-Connecting-IP' || char(10) || 'True-Client-IP';
