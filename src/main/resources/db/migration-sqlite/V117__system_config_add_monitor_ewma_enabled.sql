INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'monitorEwmaEnabled', '监控图平滑(EWMA)开关', 'false'
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'monitorEwmaEnabled');