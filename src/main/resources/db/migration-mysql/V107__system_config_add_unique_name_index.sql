-- 给 system_config.name 加唯一约束, 从数据库层杜绝同名重复(配合 V106 去重)
-- 必须排在 V106 之后执行, 否则存量重复会导致建索引失败
-- 用前缀长度 191 兼容 MySQL 5.7 在 utf8mb4 下的索引长度限制(innodb_large_prefix 关闭时单列上限 767 字节);
-- 配置键 name 实际值远短于 191 字符, 前缀唯一等价于完整唯一约束.
create unique index uk_system_config_name on system_config(`name`(191));
