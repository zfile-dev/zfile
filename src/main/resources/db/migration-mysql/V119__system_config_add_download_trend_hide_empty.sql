INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'downloadTrendHideEmpty', '下载趋势隐藏空值', 'false'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'downloadTrendHideEmpty');
