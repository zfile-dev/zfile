-- 清理历史遗留的 domain 配置，避免继续落入运行时兼容分支
delete from system_config where name = 'domain';
