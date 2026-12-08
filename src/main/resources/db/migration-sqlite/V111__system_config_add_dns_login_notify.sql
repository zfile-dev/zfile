INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'dnsLoginNotifyDisabled', 'DNS 登录提醒开关', 'false'
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'dnsLoginNotifyDisabled');
