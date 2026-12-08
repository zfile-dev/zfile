CREATE TABLE IF NOT EXISTS `user_2fa`
(
    `id`         INT AUTO_INCREMENT PRIMARY KEY COMMENT '主键 ID',
    `user_id`    INT          NOT NULL COMMENT '用户ID',
    `secret`     VARCHAR(255) NOT NULL COMMENT '2FA 密钥',
    `enabled`    BIT          NOT NULL DEFAULT 0 COMMENT '是否启用',
    `created_at` DATETIME     NOT NULL COMMENT '创建时间',
    `updated_at` DATETIME     NULL COMMENT '更新时间',
    UNIQUE KEY `idx_user_2fa_user_id` (`user_id`)
) DEFAULT CHARSET = utf8mb4
    COMMENT = '用户双因素认证表';
