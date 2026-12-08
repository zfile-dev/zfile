INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'downloadTrendSmooth', '下载趋势曲线平滑', 'true'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'downloadTrendSmooth');
