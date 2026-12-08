INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'dashboardSectionOrder', '仪表盘区块排序', '["kpi","monitor","security","download","mounts","build","dns"]'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'dashboardSectionOrder');
