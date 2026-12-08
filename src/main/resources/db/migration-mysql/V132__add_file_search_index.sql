CREATE TABLE IF NOT EXISTS `file_search_index`
(
    `id`              BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键 ID',
    `user_id`         INT           NOT NULL COMMENT '用户 ID',
    `storage_id`      INT           NOT NULL COMMENT '存储源 ID',
    `root_path_hash`  CHAR(32)      NOT NULL COMMENT '用户根路径哈希',
    `path`            VARCHAR(2048) NOT NULL COMMENT '相对用户根目录的父目录路径',
    `file_name`       VARCHAR(255)  NOT NULL COMMENT '文件或文件夹名称',
    `file_name_lower` VARCHAR(255)  NOT NULL COMMENT '小写文件名，用于忽略大小写搜索',
    `file_type`       VARCHAR(20)   NOT NULL COMMENT 'FILE / FOLDER',
    `file_size`       BIGINT        NULL COMMENT '文件大小',
    `file_time`       DATETIME      NULL COMMENT '文件修改时间',
    `file_url`        TEXT          NULL COMMENT '已处理的下载地址',
    `password_protected` BIT        NULL COMMENT '是否为密码保护文件夹',
    `update_time`     DATETIME      NOT NULL COMMENT '索引更新时间',
    KEY `idx_file_search_scope` (`user_id`, `storage_id`, `root_path_hash`),
    KEY `idx_file_search_directory` (`user_id`, `storage_id`, `root_path_hash`, `path`(191)),
    KEY `idx_file_search_name_lower` (`file_name_lower`)
) DEFAULT CHARSET = utf8mb4
    COMMENT = '用户文件搜索索引';
