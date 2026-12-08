INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'customClientIpHeaders', '自定义客户端真实 IP 请求头', 'CF-Connecting-IP\nEO-Connecting-IP\nTrue-Client-IP'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'customClientIpHeaders');
