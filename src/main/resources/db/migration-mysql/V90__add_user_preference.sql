CREATE TABLE IF NOT EXISTS `user_preference`
(
    `id`               INT AUTO_INCREMENT PRIMARY KEY COMMENT '主键 ID',
    `user_id`          INT          NOT NULL COMMENT '用户 ID',
    `preference_key`   VARCHAR(128) NOT NULL COMMENT '偏好键',
    `preference_value` TEXT         NOT NULL COMMENT '偏好值 JSON',
    `create_time`      DATETIME     NOT NULL COMMENT '创建时间',
    `update_time`      DATETIME     NOT NULL COMMENT '更新时间',
    UNIQUE KEY `idx_user_preference_user_key` (`user_id`, `preference_key`),
    KEY `idx_user_preference_user_id` (`user_id`)
) DEFAULT CHARSET = utf8mb4
    COMMENT = '用户个人偏好表';
