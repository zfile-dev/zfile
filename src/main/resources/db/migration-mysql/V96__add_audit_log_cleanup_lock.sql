INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'auditLogCleanupLock', '审计日志清理任务锁', NULL
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'auditLogCleanupLock');
