INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'dnsMode', 'DNS 模式', 'system' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'dnsMode');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'customDnsServer', '自定义 DNS 地址', NULL FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'customDnsServer');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'dnsLastCheckTime', '最近一次 DNS 检测时间戳', NULL FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'dnsLastCheckTime');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'dnsLastCheckStatus', '最近一次 DNS 检测状态', 'unknown' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'dnsLastCheckStatus');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'dnsLastCheckMessage', '最近一次 DNS 检测摘要', '尚未检测' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'dnsLastCheckMessage');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'dnsLastCheckDetails', '最近一次 DNS 检测详情', NULL FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'dnsLastCheckDetails');
