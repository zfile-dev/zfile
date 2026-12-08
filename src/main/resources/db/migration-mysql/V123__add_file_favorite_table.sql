CREATE TABLE IF NOT EXISTS `file_favorite`
(
    `id`          INT AUTO_INCREMENT PRIMARY KEY COMMENT '主键 ID',
    `user_id`     INT           NOT NULL COMMENT '用户 ID',
    `storage_id`  INT           NOT NULL COMMENT '存储源 ID(稳定主键)',
    `file_path`   VARCHAR(1024) NOT NULL COMMENT '文件完整路径 fullPath',
    `path_hash`   CHAR(32)      NOT NULL COMMENT 'md5(file_path), 唯一约束用',
    `file_name`   VARCHAR(255)  NOT NULL COMMENT '冗余文件名(展示/排序)',
    `file_type`   VARCHAR(20)   NOT NULL COMMENT 'FILE / FOLDER',
    `create_time` DATETIME      NOT NULL COMMENT '收藏时间',
    UNIQUE KEY `idx_file_favorite_user_storage_path` (`user_id`, `storage_id`, `path_hash`),
    KEY `idx_file_favorite_user` (`user_id`)
) DEFAULT CHARSET = utf8mb4
    COMMENT = '用户文件收藏表';
