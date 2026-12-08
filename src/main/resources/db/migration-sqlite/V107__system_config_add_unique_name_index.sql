-- 给 system_config.name 加唯一约束, 从数据库层杜绝同名重复(配合 V106 去重)
-- 必须排在 V106 之后执行, 否则存量重复会导致建索引失败
create unique index if not exists uk_system_config_name on system_config(`name`);
