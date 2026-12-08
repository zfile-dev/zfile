INSERT INTO system_config (name, title, value) VALUES
('dirCacheMaxMemoryMb', '目录缓存内存上限（MB）', '256'),
('dirCacheRefreshIntervalSeconds', '目录缓存手动刷新间隔（秒）', '10'),
('dirCacheDefaultTtlSeconds', '新启用目录缓存的存储源默认过期时间（秒）', '1800');

CREATE TABLE IF NOT EXISTS `dir_cache_storage_setting`
(
    `storage_id`           INT         NOT NULL PRIMARY KEY COMMENT '存储源 ID',
    `enabled`              BIT         NOT NULL COMMENT '是否启用目录缓存',
    `default_ttl_seconds`  INT         NOT NULL COMMENT '默认过期时间（秒）',
    `user_min_ttl_seconds` INT         NOT NULL COMMENT '用户可设置的最短过期时间（秒）',
    `user_max_ttl_seconds` INT         NOT NULL COMMENT '用户可设置的最长过期时间（秒）',
    `user_allow_disable`   BIT         NOT NULL COMMENT '是否允许用户将目录设为不缓存'
) DEFAULT CHARSET = utf8mb4
    COMMENT = '存储源目录缓存设置';

CREATE TABLE IF NOT EXISTS `dir_cache_rule`
(
    `id`             INT AUTO_INCREMENT PRIMARY KEY COMMENT '主键 ID',
    `storage_id`     INT           NOT NULL COMMENT '存储源 ID',
    `path`           VARCHAR(1024) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL COMMENT '相对存储源根目录的绝对路径',
    `ttl_seconds`    INT           NOT NULL COMMENT '过期时间（秒），0 表示不缓存',
    `update_user_id` INT COMMENT '最后修改的用户 ID',
    `update_time`    DATETIME      NOT NULL COMMENT '最后修改时间',
    KEY `idx_dir_cache_rule_storage` (`storage_id`)
) DEFAULT CHARSET = utf8mb4
    COMMENT = '目录缓存过期规则';

-- 管理员（ID 固定为 1）默认拥有目录缓存权限，其余用户由管理员按需授予。
UPDATE user
SET default_permissions = CASE WHEN default_permissions IS NULL OR default_permissions = ''
    THEN 'refreshDirCache,clearDirCache,setDirCacheRule'
    ELSE CONCAT(default_permissions, ',refreshDirCache,clearDirCache,setDirCacheRule') END
WHERE id = 1
  AND (default_permissions IS NULL OR CONCAT(',', REPLACE(default_permissions, ' ', ''), ',') NOT LIKE '%,refreshDirCache,%');

UPDATE user_storage_source
SET permissions = CASE WHEN permissions IS NULL OR permissions = ''
    THEN 'refreshDirCache,clearDirCache,setDirCacheRule'
    ELSE CONCAT(permissions, ',refreshDirCache,clearDirCache,setDirCacheRule') END
WHERE user_id = 1
  AND (permissions IS NULL OR CONCAT(',', REPLACE(permissions, ' ', ''), ',') NOT LIKE '%,refreshDirCache,%');

INSERT INTO dir_cache_storage_setting
    (storage_id, enabled, default_ttl_seconds, user_min_ttl_seconds, user_max_ttl_seconds, user_allow_disable)
SELECT id, TRUE, 1800, 60, 86400, TRUE
FROM storage_source
WHERE search_enable = TRUE AND search_mode = 'SEARCH_CACHE';

DROP TABLE IF EXISTS file_search_index;
