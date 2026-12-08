CREATE TABLE IF NOT EXISTS `ldap_config`
(
    `id`                            INT           NOT NULL PRIMARY KEY COMMENT '固定配置 ID',
    `enabled`                       BIT           NOT NULL DEFAULT 0 COMMENT '是否启用',
    `login_tab_name`                VARCHAR(64)   NOT NULL DEFAULT 'LDAP 登录' COMMENT '登录页签名称',
    `protocol`                      VARCHAR(16)   NOT NULL DEFAULT 'LDAP' COMMENT '连接协议',
    `server_address`                VARCHAR(255)  NULL COMMENT '服务器地址',
    `bind_username`                 VARCHAR(512)  NULL COMMENT '服务账号',
    `bind_password`                 VARCHAR(1024) NULL COMMENT '服务账号密码',
    `skip_certificate_verification` BIT           NOT NULL DEFAULT 0 COMMENT '是否忽略 TLS 证书校验',
    `base_dn`                       VARCHAR(512)  NULL COMMENT 'Base DN',
    `user_search_base_dn`           VARCHAR(512)  NULL COMMENT '用户搜索 Base DN',
    `user_search_filter`            VARCHAR(1024) NULL COMMENT '用户搜索过滤器',
    `stable_id_attribute`           VARCHAR(255)  NULL COMMENT '稳定用户标识属性',
    `username_attribute`            VARCHAR(255)  NULL COMMENT '用户名属性',
    `nickname_attribute`            VARCHAR(255)  NULL COMMENT '昵称属性',
    `email_attribute`               VARCHAR(255)  NULL COMMENT '邮箱属性',
    `create_time`                   DATETIME      NULL COMMENT '创建时间',
    `update_time`                   DATETIME      NULL COMMENT '更新时间'
) DEFAULT CHARSET = utf8mb4 COMMENT = 'LDAP 配置表';

INSERT INTO `ldap_config` (`id`, `enabled`, `login_tab_name`, `protocol`, `skip_certificate_verification`, `create_time`)
VALUES (1, 0, 'LDAP 登录', 'LDAP', 0, CURRENT_TIMESTAMP);

CREATE TABLE IF NOT EXISTS `ldap_user_binding`
(
    `id`          INT AUTO_INCREMENT PRIMARY KEY COMMENT '主键 ID',
    `config_id`   INT          NOT NULL COMMENT 'LDAP 配置 ID',
    `user_id`     INT          NOT NULL COMMENT 'ZFile 用户 ID',
    `stable_id`   VARCHAR(512) NOT NULL COMMENT 'LDAP 稳定用户标识',
    `create_time` DATETIME     NOT NULL COMMENT '创建时间',
    `update_time` DATETIME     NOT NULL COMMENT '更新时间',
    UNIQUE KEY `uk_ldap_user_binding_config_stable_id` (`config_id`, `stable_id`),
    UNIQUE KEY `uk_ldap_user_binding_user_id` (`user_id`)
) DEFAULT CHARSET = utf8mb4 COMMENT = 'LDAP 用户绑定表';

INSERT INTO `user` (`id`, `username`, `nickname`, `email_verified`, `password`, `enable`, `create_time`, `default_permissions`)
VALUES (-1, 'ldap-template', 'LDAP 虚拟新用户', 0, NULL, 1, CURRENT_TIMESTAMP, '');
