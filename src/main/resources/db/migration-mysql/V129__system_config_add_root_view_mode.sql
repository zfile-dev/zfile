INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'rootViewMode', '首页视图模式',
       CASE
           WHEN LOWER(TRIM(COALESCE((SELECT value FROM system_config WHERE name = 'rootShowStorage' LIMIT 1), 'true'))) = 'false'
               THEN 'first'
           ELSE 'all'
       END
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'rootViewMode');

DELETE FROM system_config WHERE name = 'rootShowStorage';
