-- 移除已废弃的审计日志清理锁配置行（锁逻辑已删；V96 已发版不可回改，故用本迁移清理）。
DELETE FROM system_config WHERE `name` = 'auditLogCleanupLock';
