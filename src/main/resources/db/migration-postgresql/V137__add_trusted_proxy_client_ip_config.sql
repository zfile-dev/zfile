INSERT INTO system_config (name, title, value)
SELECT 'trustedProxyCidrs', '可信代理 IP/CIDR', '0.0.0.0/0' || chr(10) || '::/0'
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'trustedProxyCidrs');

UPDATE system_config
SET value =
    'CF-Connecting-IP' || chr(10) ||
    'EO-Connecting-IP' || chr(10) ||
    'True-Client-IP' || chr(10) ||
    'X-Forwarded-For' || chr(10) ||
    'X-Real-IP' || chr(10) ||
    'Proxy-Client-IP' || chr(10) ||
    'WL-Proxy-Client-IP' || chr(10) ||
    'HTTP_CLIENT_IP' || chr(10) ||
    'HTTP_X_FORWARDED_FOR'
WHERE name = 'customClientIpHeaders'
  AND replace(value, chr(13), '') =
      'CF-Connecting-IP' || chr(10) || 'EO-Connecting-IP' || chr(10) || 'True-Client-IP';
