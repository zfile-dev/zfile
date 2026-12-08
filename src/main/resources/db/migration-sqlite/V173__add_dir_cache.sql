INSERT INTO system_config (name, title, value) VALUES
('dirCacheMaxMemoryMb', '目录缓存内存上限（MB）', '256'),
('dirCacheRefreshIntervalSeconds', '目录缓存手动刷新间隔（秒）', '10'),
('dirCacheDefaultTtlSeconds', '新启用目录缓存的存储源默认过期时间（秒）', '1800');

create table if not exists dir_cache_storage_setting
(
    storage_id           integer primary key,
    enabled              bit          not null,
    default_ttl_seconds  integer      not null,
    user_min_ttl_seconds integer      not null,
    user_max_ttl_seconds integer      not null,
    user_allow_disable   bit          not null
);

create table if not exists dir_cache_rule
(
    id             integer primary key autoincrement,
    storage_id     integer       not null,
    path           varchar(1024) not null, -- 相对存储源根目录的绝对路径
    ttl_seconds    integer       not null, -- 0 表示不缓存
    update_user_id integer,
    update_time    datetime      not null
);
create index idx_dir_cache_rule_storage on dir_cache_rule (storage_id);

-- 管理员（ID 固定为 1）默认拥有目录缓存权限，其余用户由管理员按需授予。
UPDATE user
SET default_permissions = CASE WHEN default_permissions IS NULL OR default_permissions = ''
    THEN 'refreshDirCache,clearDirCache,setDirCacheRule'
    ELSE default_permissions || ',refreshDirCache,clearDirCache,setDirCacheRule' END
WHERE id = 1
  AND (default_permissions IS NULL OR instr(',' || replace(default_permissions, ' ', '') || ',', ',refreshDirCache,') = 0);

UPDATE user_storage_source
SET permissions = CASE WHEN permissions IS NULL OR permissions = ''
    THEN 'refreshDirCache,clearDirCache,setDirCacheRule'
    ELSE permissions || ',refreshDirCache,clearDirCache,setDirCacheRule' END
WHERE user_id = 1
  AND (permissions IS NULL OR instr(',' || replace(permissions, ' ', '') || ',', ',refreshDirCache,') = 0);

INSERT INTO dir_cache_storage_setting
    (storage_id, enabled, default_ttl_seconds, user_min_ttl_seconds, user_max_ttl_seconds, user_allow_disable)
SELECT id, TRUE, 1800, 60, 86400, TRUE
FROM storage_source
WHERE search_enable = TRUE AND search_mode = 'SEARCH_CACHE';

DROP TABLE IF EXISTS file_search_index;
