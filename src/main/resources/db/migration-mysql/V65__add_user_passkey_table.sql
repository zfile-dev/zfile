CREATE TABLE IF NOT EXISTS `user_passkey`
(
    `id`              INT AUTO_INCREMENT PRIMARY KEY COMMENT '主键 ID',
    `user_id`         INT          NOT NULL COMMENT '用户ID',
    `credential_id`   VARCHAR(255) NOT NULL COMMENT '凭证ID',
    `public_key_cose` BLOB         NOT NULL COMMENT '公钥(COSE)',
    `sign_count`      BIGINT       NOT NULL DEFAULT 0 COMMENT '签名计数',
    `aaguid`          VARCHAR(36)  NULL COMMENT '设备标识(AAGUID)',
    `device_name`     VARCHAR(255) NULL COMMENT '设备名称',
    `transports`      VARCHAR(255) NULL COMMENT '传输方式',
    `created_at`      DATETIME     NOT NULL COMMENT '创建时间',
    `last_used_at`    DATETIME     NULL COMMENT '最后使用时间',
    UNIQUE KEY `idx_user_passkey_credential_id` (`credential_id`),
    KEY `idx_user_passkey_user_id` (`user_id`)
) DEFAULT CHARSET = utf8mb4
    COMMENT = '用户 Passkey 凭证表';

