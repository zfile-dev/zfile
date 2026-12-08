INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'sessionPersistentEnabled', '无 Redis 时是否启用数据库会话持久化', 'true'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'sessionPersistentEnabled');
