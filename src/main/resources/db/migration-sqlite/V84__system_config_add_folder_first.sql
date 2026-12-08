INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'folderFirst', '文件夹始终排在文件前面', 'true'
WHERE NOT EXISTS (
    SELECT 1 FROM system_config WHERE name = 'folderFirst'
);
