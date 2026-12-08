INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'uploadIgnorePatterns', '上传忽略文件规则', '.DS_Store
Thumbs.db
desktop.ini
._*' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'uploadIgnorePatterns');
