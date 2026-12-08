CREATE TABLE IF NOT EXISTS `sa_token_data`
(
    `key_name`    VARCHAR(255) PRIMARY KEY COMMENT 'Sa-Token 数据 key',
    `value_text`  LONGTEXT     NULL COMMENT '序列化后的数据',
    `value_type`  VARCHAR(16)  NOT NULL COMMENT '数据类型：STRING/OBJECT',
    `expire_time` BIGINT       NOT NULL COMMENT '过期时间戳，单位毫秒；-1 表示永不过期',
    `create_time` DATETIME     NOT NULL COMMENT '创建时间',
    `update_time` DATETIME     NOT NULL COMMENT '更新时间',
    KEY `idx_sa_token_data_expire_time` (`expire_time`)
) DEFAULT CHARSET = utf8mb4
    COMMENT = 'Sa-Token 会话数据表';
