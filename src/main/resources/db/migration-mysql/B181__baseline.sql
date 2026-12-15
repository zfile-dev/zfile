-- MySQL 空库直接建立 V181 的结构和初始数据，避免执行依赖 MD5() 的 V135。
-- 已有库仍按版本迁移，后续变更只追加 V 脚本。

CREATE TABLE `access_rule_item` (
    `id` int NOT NULL AUTO_INCREMENT COMMENT '访问规则项 ID',
    `policy_id` int NOT NULL COMMENT '策略 ID',
    `rule_kind` varchar(32) NOT NULL COMMENT '规则类型',
    `decision` varchar(16) DEFAULT NULL COMMENT '裁决结果: ALLOW, DENY',
    `expression` varchar(1024) DEFAULT NULL COMMENT '路径、关键词或扩展名列表',
    `object_type` varchar(16) NOT NULL DEFAULT 'ALL' COMMENT '匹配对象: FILE, DIR, ALL',
    `path_match_type` varchar(16) DEFAULT NULL COMMENT '路径匹配类型: EXACT, TREE, GLOB',
    `scope_type` varchar(16) NOT NULL COMMENT '用户范围: ALL, USERS',
    `enabled` boolean NOT NULL DEFAULT '1' COMMENT '是否启用',
    `priority` int NOT NULL DEFAULT '0' COMMENT '同等具体度下的最终优先级',
    `remark` text COMMENT '备注',
    `create_time` datetime DEFAULT NULL COMMENT '创建时间',
    `update_time` datetime DEFAULT NULL COMMENT '更新时间',
    `view_mode` varchar(32) DEFAULT NULL COMMENT '浏览规则隐藏方式',
    `effective_start_time` datetime DEFAULT NULL COMMENT '访问规则生效起始时间, 为空表示无起始限制',
    `effective_end_time` datetime DEFAULT NULL COMMENT '访问规则生效结束时间, 为空表示永不过期',
    PRIMARY KEY (`id`),
    KEY `idx_access_rule_item_policy_enabled` (`policy_id`, `enabled`)
) ENGINE=InnoDB COMMENT='存储源访问规则项';

CREATE TABLE `access_rule_item_user` (
    `id` int NOT NULL AUTO_INCREMENT COMMENT '规则项用户关联 ID',
    `rule_item_id` int NOT NULL COMMENT '规则项 ID',
    `user_id` int NOT NULL COMMENT '用户 ID',
    `create_time` datetime DEFAULT NULL COMMENT '创建时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_access_rule_item_user` (`rule_item_id`, `user_id`),
    KEY `idx_access_rule_item_user_user` (`user_id`, `rule_item_id`)
) ENGINE=InnoDB COMMENT='访问规则项指定用户';

CREATE TABLE `access_rule_policy` (
    `id` int NOT NULL AUTO_INCREMENT COMMENT '访问规则策略 ID',
    `storage_id` int NOT NULL COMMENT '存储源 ID',
    `capability` varchar(32) NOT NULL COMMENT '规则能力: VIEW, UPLOAD',
    `apply_to_rename` boolean NOT NULL DEFAULT '1' COMMENT '上传规则是否应用于重命名',
    `version` int NOT NULL DEFAULT '0' COMMENT '乐观锁版本',
    `create_time` datetime DEFAULT NULL COMMENT '创建时间',
    `update_time` datetime DEFAULT NULL COMMENT '更新时间',
    `check_inaccessible_children_on_delete` boolean NOT NULL DEFAULT '1' COMMENT '删除目录时检查禁止访问的文件子项',
    `check_upload_children_on_move_rename` boolean NOT NULL DEFAULT '1' COMMENT '移动或重命名目录时检查子项上传规则',
    `check_upload_children_on_copy` boolean NOT NULL DEFAULT '0' COMMENT '复制目录时检查子项上传规则',
    `check_path_children_on_folder_operations` boolean NOT NULL DEFAULT '1' COMMENT '目录操作时检查路径规则限制的子项',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_access_rule_policy_storage_capability` (`storage_id`, `capability`)
) ENGINE=InnoDB COMMENT='存储源访问规则策略';

CREATE TABLE `account_email_code` (
    `id` int NOT NULL AUTO_INCREMENT,
    `purpose` varchar(32) NOT NULL COMMENT 'BIND_EMAIL/RESET_PASSWORD',
    `user_id` int NOT NULL COMMENT '用户 ID',
    `email` varchar(320) NOT NULL COMMENT '标准化邮箱',
    `request_token` varchar(64) NOT NULL COMMENT '本次发送标识',
    `code_hash` varchar(128) NOT NULL COMMENT '验证码摘要',
    `code_salt` varchar(64) NOT NULL COMMENT '验证码盐值',
    `status` varchar(16) NOT NULL COMMENT 'PENDING/ACTIVE/CONSUMED/INVALID',
    `expires_at` datetime NOT NULL COMMENT '过期时间',
    `attempt_count` int NOT NULL DEFAULT '0' COMMENT '错误尝试次数',
    `request_ip` varchar(64) DEFAULT NULL COMMENT '请求 IP',
    `last_send_at` datetime NOT NULL COMMENT '最近发送时间',
    `consumed_at` datetime DEFAULT NULL COMMENT '消费时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_account_email_code_purpose_user` (`purpose`, `user_id`),
    UNIQUE KEY `uk_account_email_code_token` (`request_token`),
    KEY `idx_account_email_code_ip_time` (`request_ip`, `last_send_at`)
) ENGINE=InnoDB COMMENT='账号邮箱安全验证码';

CREATE TABLE `audit_log` (
    `id` int NOT NULL AUTO_INCREMENT,
    `type` varchar(64) NOT NULL COMMENT '审计类型',
    `action` varchar(64) NOT NULL COMMENT '审计动作',
    `result` varchar(32) NOT NULL COMMENT '审计结果',
    `actor_id` int DEFAULT NULL COMMENT '操作者 ID',
    `actor_name` varchar(128) DEFAULT NULL COMMENT '操作者名称',
    `resource_type` varchar(64) DEFAULT NULL COMMENT '资源类型',
    `resource_id` varchar(128) DEFAULT NULL COMMENT '资源 ID',
    `resource_name` varchar(255) DEFAULT NULL COMMENT '资源名称',
    `ip` varchar(255) DEFAULT NULL COMMENT '访问 IP',
    `user_agent` varchar(512) DEFAULT NULL COMMENT 'User-Agent',
    `trace_id` varchar(64) DEFAULT NULL COMMENT 'Trace ID',
    `summary` varchar(512) DEFAULT NULL COMMENT '摘要',
    `detail` text COMMENT '详情',
    `create_time` datetime NOT NULL COMMENT '创建时间',
    PRIMARY KEY (`id`),
    KEY `idx_audit_log_create_time` (`create_time`),
    KEY `idx_audit_log_type_action_time` (`type`, `action`, `create_time`),
    KEY `idx_audit_log_actor_time` (`actor_id`, `create_time`),
    KEY `idx_audit_log_ip_time` (`ip`, `create_time`)
) ENGINE=InnoDB COMMENT='审计日志';

CREATE TABLE `dir_cache_rule` (
    `id` int NOT NULL AUTO_INCREMENT COMMENT '主键 ID',
    `storage_id` int NOT NULL COMMENT '存储源 ID',
    `path` varchar(1024) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL COMMENT '相对存储源根目录的绝对路径',
    `ttl_seconds` int NOT NULL COMMENT '过期时间（秒），0 表示不缓存',
    `update_user_id` int DEFAULT NULL COMMENT '最后修改的用户 ID',
    `update_time` datetime NOT NULL COMMENT '最后修改时间',
    PRIMARY KEY (`id`),
    KEY `idx_dir_cache_rule_storage` (`storage_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='目录缓存过期规则';

CREATE TABLE `dir_cache_storage_setting` (
    `storage_id` int NOT NULL COMMENT '存储源 ID',
    `enabled` bit(1) NOT NULL COMMENT '是否启用目录缓存',
    `default_ttl_seconds` int NOT NULL COMMENT '默认过期时间（秒）',
    `user_min_ttl_seconds` int NOT NULL COMMENT '用户可设置的最短过期时间（秒）',
    `user_max_ttl_seconds` int NOT NULL COMMENT '用户可设置的最长过期时间（秒）',
    `user_allow_disable` bit(1) NOT NULL COMMENT '是否允许用户将目录设为不缓存',
    PRIMARY KEY (`storage_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='存储源目录缓存设置';

CREATE TABLE `download_log` (
    `id` int NOT NULL AUTO_INCREMENT,
    `path` varchar(2048) DEFAULT NULL COMMENT '文件路径',
    `storage_key` varchar(64) DEFAULT NULL COMMENT '存储源 key',
    `create_time` datetime DEFAULT NULL COMMENT '访问时间',
    `ip` varchar(64) DEFAULT NULL COMMENT '访问 ip',
    `user_agent` varchar(2048) DEFAULT NULL COMMENT '访问 user_agent',
    `referer` varchar(2048) DEFAULT NULL COMMENT '访问 referer',
    `short_key` varchar(255) DEFAULT NULL COMMENT '短链 key',
    `share_key` varchar(64) DEFAULT NULL,
    `file_count` int DEFAULT '1',
    `file_list` text,
    `download_type` varchar(32) DEFAULT NULL,
    `storage_name` varchar(255) DEFAULT NULL,
    PRIMARY KEY (`id`),
    KEY `idx_download_log_create_time` (`create_time`),
    KEY `idx_download_log_storage_time` (`storage_key`, `create_time`),
    KEY `idx_download_log_short_key` (`short_key`),
    KEY `idx_download_log_share_key` (`share_key`),
    KEY `idx_download_log_download_type` (`download_type`)
) ENGINE=InnoDB COMMENT='文件下载日志';

CREATE TABLE `file_favorite` (
    `id` int NOT NULL AUTO_INCREMENT COMMENT '主键 ID',
    `user_id` int NOT NULL COMMENT '用户 ID',
    `storage_id` int NOT NULL COMMENT '存储源 ID(稳定主键)',
    `file_path` text CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL COMMENT '相对存储源根目录的绝对路径',
    `path_hash` char(32) NOT NULL COMMENT '存储源根口径绝对路径 MD5',
    `file_name` varchar(255) NOT NULL COMMENT '冗余文件名(展示/排序)',
    `file_type` varchar(20) NOT NULL COMMENT 'FILE / FOLDER',
    `create_time` datetime NOT NULL COMMENT '收藏时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `idx_file_favorite_user_storage_path` (`user_id`, `storage_id`, `path_hash`),
    KEY `idx_file_favorite_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户文件收藏表';

CREATE TABLE `filter_config` (
    `id` int NOT NULL AUTO_INCREMENT,
    `storage_id` int DEFAULT NULL COMMENT '存储源 ID',
    `expression` varchar(512) DEFAULT NULL COMMENT '路径表达式',
    `description` varchar(255) DEFAULT NULL COMMENT '表达式描述',
    `mode` varchar(255) DEFAULT NULL,
    `match_mode` varchar(32) DEFAULT NULL COMMENT '文件过滤规则匹配模式',
    `match_target` varchar(255) DEFAULT NULL COMMENT '文件过滤规则匹配目标',
    `effective_start_time` datetime DEFAULT NULL COMMENT '文件过滤规则生效起始时间, 为空表示无起始限制',
    `effective_end_time` datetime DEFAULT NULL COMMENT '文件过滤规则生效结束时间, 为空表示永不过期',
    PRIMARY KEY (`id`)
) ENGINE=InnoDB COMMENT='过滤设置';

CREATE TABLE `ldap_config` (
    `id` int NOT NULL COMMENT '固定配置 ID',
    `enabled` bit(1) NOT NULL DEFAULT b'0' COMMENT '是否启用',
    `login_tab_name` varchar(64) NOT NULL DEFAULT 'LDAP 登录' COMMENT '登录页签名称',
    `protocol` varchar(16) NOT NULL DEFAULT 'LDAP' COMMENT '连接协议',
    `server_address` varchar(255) DEFAULT NULL COMMENT '服务器地址',
    `bind_username` varchar(512) DEFAULT NULL COMMENT '服务账号',
    `bind_password` varchar(1024) DEFAULT NULL COMMENT '服务账号密码',
    `skip_certificate_verification` bit(1) NOT NULL DEFAULT b'0' COMMENT '是否忽略 TLS 证书校验',
    `base_dn` varchar(512) DEFAULT NULL COMMENT 'Base DN',
    `user_search_base_dn` varchar(512) DEFAULT NULL COMMENT '用户搜索 Base DN',
    `user_search_filter` varchar(1024) DEFAULT NULL COMMENT '用户搜索过滤器',
    `stable_id_attribute` varchar(255) DEFAULT NULL COMMENT '稳定用户标识属性',
    `username_attribute` varchar(255) DEFAULT NULL COMMENT '用户名属性',
    `nickname_attribute` varchar(255) DEFAULT NULL COMMENT '昵称属性',
    `email_attribute` varchar(255) DEFAULT NULL COMMENT '邮箱属性',
    `create_time` datetime DEFAULT NULL COMMENT '创建时间',
    `update_time` datetime DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='LDAP 配置表';

CREATE TABLE `ldap_user_binding` (
    `id` int NOT NULL AUTO_INCREMENT COMMENT '主键 ID',
    `config_id` int NOT NULL COMMENT 'LDAP 配置 ID',
    `user_id` int NOT NULL COMMENT 'ZFile 用户 ID',
    `stable_id` varchar(512) NOT NULL COMMENT 'LDAP 稳定用户标识',
    `stable_id_hash` char(64) CHARACTER SET ascii COLLATE ascii_bin DEFAULT NULL COMMENT 'LDAP 稳定用户标识 SHA-256',
    `create_time` datetime NOT NULL COMMENT '创建时间',
    `update_time` datetime NOT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_ldap_user_binding_user_id` (`user_id`),
    UNIQUE KEY `uk_ldap_user_binding_config_stable_id_hash` (`config_id`, `stable_id_hash`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='LDAP 用户绑定表';

CREATE TABLE `login_log` (
    `id` int NOT NULL AUTO_INCREMENT,
    `username` varchar(255) DEFAULT NULL COMMENT '用户名',
    `nickname` varchar(255) DEFAULT NULL COMMENT '用户昵称',
    `password` varchar(255) DEFAULT NULL COMMENT '密码',
    `create_time` datetime DEFAULT NULL COMMENT '登录时间',
    `ip` varchar(64) DEFAULT NULL COMMENT '登录 ip',
    `user_agent` varchar(2048) DEFAULT NULL COMMENT '登录 user_agent',
    `referer` varchar(2048) DEFAULT NULL COMMENT '登录 referer',
    `result` varchar(255) DEFAULT NULL COMMENT '登录结果',
    PRIMARY KEY (`id`),
    KEY `idx_login_log_create_time` (`create_time`)
) ENGINE=InnoDB COMMENT='登录日志';

CREATE TABLE `mail_config` (
    `id` int NOT NULL,
    `host` varchar(255) DEFAULT NULL COMMENT 'SMTP 主机',
    `port` int DEFAULT NULL COMMENT 'SMTP 端口',
    `username` varchar(320) DEFAULT NULL COMMENT 'SMTP 用户名',
    `password` text COMMENT 'SMTP 密码',
    `from_address` varchar(320) DEFAULT NULL COMMENT '发件邮箱',
    `from_name` varchar(255) DEFAULT NULL COMMENT '发件人名称',
    `security_mode` varchar(16) NOT NULL DEFAULT 'STARTTLS' COMMENT 'NONE/STARTTLS/SSL_TLS',
    `connection_timeout_ms` int NOT NULL DEFAULT '5000' COMMENT '连接超时毫秒',
    `read_timeout_ms` int NOT NULL DEFAULT '10000' COMMENT '读取超时毫秒',
    `write_timeout_ms` int NOT NULL DEFAULT '10000' COMMENT '写入超时毫秒',
    `update_time` datetime DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`)
) ENGINE=InnoDB COMMENT='邮件服务配置';

CREATE TABLE `mail_template` (
    `id` int NOT NULL AUTO_INCREMENT,
    `type` varchar(32) NOT NULL COMMENT '模板类型',
    `subject` varchar(255) NOT NULL COMMENT '邮件标题',
    `html_content` longtext NOT NULL COMMENT 'HTML 正文',
    `text_content` text COMMENT '纯文本正文',
    `update_time` datetime DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_mail_template_type` (`type`)
) ENGINE=InnoDB COMMENT='邮件模板';

CREATE TABLE `mcp_key` (
    `id` int NOT NULL AUTO_INCREMENT,
    `user_id` int NOT NULL,
    `name` varchar(64) NOT NULL,
    `key_prefix` varchar(32) NOT NULL,
    `key_hint` varchar(16) NOT NULL,
    `key_hash` varchar(64) NOT NULL,
    `create_time` datetime NOT NULL,
    `last_used_time` datetime DEFAULT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_mcp_key_user_id` (`user_id`),
    UNIQUE KEY `uk_mcp_key_hash` (`key_hash`)
) ENGINE=InnoDB;

CREATE TABLE `network_proxy` (
    `id` bigint NOT NULL AUTO_INCREMENT,
    `name` varchar(128) NOT NULL COMMENT '代理名称',
    `type` varchar(16) NOT NULL COMMENT '代理协议 HTTP/SOCKS',
    `host` varchar(255) NOT NULL COMMENT '代理主机 IP / 域名',
    `port` int NOT NULL COMMENT '代理端口',
    `username` varchar(255) DEFAULT NULL COMMENT '代理认证用户名',
    `password` varchar(255) DEFAULT NULL COMMENT '代理认证密码',
    `remark` varchar(512) DEFAULT NULL COMMENT '备注',
    `create_time` datetime DEFAULT NULL COMMENT '创建时间',
    `update_time` datetime DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_network_proxy_name` (`name`)
) ENGINE=InnoDB COMMENT='网络出站代理池';

CREATE TABLE `onlyoffice_callback_operation` (
    `id` bigint NOT NULL AUTO_INCREMENT,
    `document_id` bigint NOT NULL COMMENT '文档 ID',
    `callback_key` varchar(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT 'DS callback key',
    `server_version` varchar(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT '' COMMENT 'DS serverVersion，无则为空串',
    `callback_status` int NOT NULL COMMENT 'callback 状态 2/3/6/7',
    `operation_type` varchar(16) NOT NULL COMMENT '操作类型 SAVE/FORCE_SAVE/RESTORE/BASELINE',
    `state` varchar(16) NOT NULL COMMENT '状态 PROCESSING/READY/FAILED',
    `error_message` text COMMENT '失败信息',
    `created_at` datetime NOT NULL COMMENT '创建时间',
    `updated_at` datetime NOT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_oo_op_dedup` (`document_id`, `callback_key`, `server_version`, `callback_status`),
    KEY `idx_oo_op_doc` (`document_id`)
) ENGINE=InnoDB COMMENT='OnlyOffice callback 幂等操作记录';

CREATE TABLE `onlyoffice_document` (
    `id` bigint NOT NULL AUTO_INCREMENT,
    `storage_id` int NOT NULL COMMENT '存储源 ID',
    `full_path` varchar(1024) NOT NULL COMMENT '文件完整路径（展示/反查）',
    `full_path_hash` char(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '完整路径 sha256',
    `current_version` int NOT NULL DEFAULT '0' COMMENT '当前版本号',
    `last_saved_at` datetime DEFAULT NULL COMMENT '最近保存时间',
    `created_at` datetime NOT NULL COMMENT '创建时间',
    `updated_at` datetime NOT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_oo_doc_storage_hash` (`storage_id`, `full_path_hash`),
    KEY `idx_oo_doc_storage_path` (`storage_id`, `full_path`(191))
) ENGINE=InnoDB COMMENT='OnlyOffice 文档元数据';

CREATE TABLE `onlyoffice_document_version` (
    `id` bigint NOT NULL AUTO_INCREMENT,
    `document_id` bigint NOT NULL COMMENT '文档 ID',
    `version` int NOT NULL COMMENT '版本号',
    `ds_key` varchar(255) CHARACTER SET ascii COLLATE ascii_bin DEFAULT NULL COMMENT '该版本 DS key 快照',
    `snapshot_path` varchar(1024) NOT NULL COMMENT '快照文件相对路径',
    `changes_path` varchar(1024) DEFAULT NULL COMMENT 'changes.zip 相对路径，baseline 为空',
    `server_version` varchar(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT '' COMMENT 'DS serverVersion，无则为空串',
    `saved_at` datetime NOT NULL COMMENT '版本保存时间',
    `last_editor_user_id` int DEFAULT NULL COMMENT '最后编辑者用户 ID',
    `editors_json` text COMMENT '全部协同编辑者 JSON',
    `changes_json` text,
    `size_bytes` bigint NOT NULL DEFAULT '0' COMMENT '快照字节数',
    `source_version` int DEFAULT NULL COMMENT 'restore 来源版本，非 restore 为空',
    `state` varchar(16) NOT NULL COMMENT '状态 READY/FAILED',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_oo_ver_doc_version` (`document_id`, `version`),
    KEY `idx_oo_ver_doc_saved` (`document_id`, `saved_at`),
    KEY `idx_oo_ver_saved` (`saved_at`)
) ENGINE=InnoDB COMMENT='OnlyOffice 文档版本';

CREATE TABLE `password_config` (
    `id` int NOT NULL AUTO_INCREMENT,
    `storage_id` int DEFAULT NULL COMMENT '存储源 ID',
    `expression` varchar(512) DEFAULT NULL COMMENT '路径表达式',
    `password` varchar(255) DEFAULT NULL COMMENT '密码',
    `description` varchar(255) DEFAULT NULL COMMENT '表达式描述',
    `match_mode` varchar(32) DEFAULT NULL COMMENT '密码规则匹配模式',
    `match_target` varchar(255) DEFAULT NULL COMMENT '密码规则匹配目标',
    `effective_start_time` datetime DEFAULT NULL COMMENT '密码规则生效起始时间, 为空表示无起始限制',
    `effective_end_time` datetime DEFAULT NULL COMMENT '密码规则生效结束时间, 为空表示永不过期',
    PRIMARY KEY (`id`)
) ENGINE=InnoDB COMMENT='密码文件夹设置';

CREATE TABLE `permission_template` (
    `id` bigint NOT NULL AUTO_INCREMENT,
    `name` varchar(128) NOT NULL COMMENT '模板名称',
    `permissions` text COMMENT '权限集合, 逗号分隔',
    `create_time` datetime DEFAULT NULL COMMENT '创建时间',
    `update_time` datetime DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`)
) ENGINE=InnoDB COMMENT='权限快捷模板';

CREATE TABLE `readme_config` (
    `id` int NOT NULL AUTO_INCREMENT,
    `storage_id` int DEFAULT NULL COMMENT '存储源 ID',
    `expression` varchar(512) DEFAULT NULL COMMENT '路径表达式',
    `description` varchar(255) DEFAULT NULL COMMENT '表达式描述',
    `readme_text` text COMMENT 'readme 文本内容, 支持 md 语法.',
    `display_mode` varchar(32) DEFAULT NULL COMMENT '显示模式，支持顶部显示: top, 底部显示:bottom, 弹窗显示: dialog',
    `path_mode` varchar(32) DEFAULT NULL,
    `match_mode` varchar(32) DEFAULT NULL COMMENT '目录文档规则匹配模式',
    `match_target` varchar(255) DEFAULT NULL COMMENT '目录文档规则匹配目标',
    `effective_start_time` datetime DEFAULT NULL COMMENT '目录文档规则生效起始时间, 为空表示无起始限制',
    `effective_end_time` datetime DEFAULT NULL COMMENT '目录文档规则生效结束时间, 为空表示永不过期',
    PRIMARY KEY (`id`)
) ENGINE=InnoDB COMMENT='readme 文档配置';

CREATE TABLE `registration_email_code` (
    `id` int NOT NULL AUTO_INCREMENT,
    `email` varchar(320) NOT NULL COMMENT '标准化邮箱',
    `request_token` varchar(64) NOT NULL COMMENT '本次发送标识',
    `code_hash` varchar(128) NOT NULL COMMENT '验证码摘要',
    `code_salt` varchar(64) NOT NULL COMMENT '验证码盐值',
    `status` varchar(16) NOT NULL COMMENT 'PENDING/ACTIVE/CONSUMED/INVALID',
    `expires_at` datetime NOT NULL COMMENT '过期时间',
    `attempt_count` int NOT NULL DEFAULT '0' COMMENT '错误尝试次数',
    `request_ip` varchar(64) DEFAULT NULL COMMENT '请求 IP',
    `last_send_at` datetime NOT NULL COMMENT '最近发送时间',
    `consumed_at` datetime DEFAULT NULL COMMENT '消费时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_registration_email_code_email` (`email`),
    UNIQUE KEY `uk_registration_email_code_token` (`request_token`),
    KEY `idx_registration_email_code_ip_time` (`request_ip`, `last_send_at`)
) ENGINE=InnoDB COMMENT='注册邮箱验证码';

CREATE TABLE `registration_invite_batch` (
    `id` int NOT NULL AUTO_INCREMENT,
    `name` varchar(128) NOT NULL COMMENT '批次名称',
    `remark` varchar(500) DEFAULT NULL COMMENT '备注',
    `max_uses_per_code` int NOT NULL DEFAULT '1' COMMENT '单码最大使用次数',
    `expires_at` datetime DEFAULT NULL COMMENT '过期时间',
    `enabled` bit(1) NOT NULL DEFAULT b'1' COMMENT '是否启用',
    `created_by` int DEFAULT NULL COMMENT '创建管理员 ID',
    `create_time` datetime NOT NULL COMMENT '创建时间',
    `update_time` datetime DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`)
) ENGINE=InnoDB COMMENT='注册邀请码批次';

CREATE TABLE `registration_invite_code` (
    `id` int NOT NULL AUTO_INCREMENT,
    `batch_id` int NOT NULL COMMENT '批次 ID',
    `code` varchar(64) DEFAULT NULL COMMENT '邀请码明文',
    `code_hash` char(64) NOT NULL COMMENT '邀请码 SHA-256 摘要',
    `masked_code` varchar(32) NOT NULL COMMENT '邀请码掩码',
    `used_count` int NOT NULL DEFAULT '0' COMMENT '已使用次数',
    `revoked` bit(1) NOT NULL DEFAULT b'0' COMMENT '是否撤销',
    `last_used_at` datetime DEFAULT NULL COMMENT '最近使用时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_registration_invite_code_hash` (`code_hash`),
    KEY `idx_registration_invite_code_batch` (`batch_id`)
) ENGINE=InnoDB COMMENT='注册邀请码';

CREATE TABLE `registration_invite_usage` (
    `id` int NOT NULL AUTO_INCREMENT,
    `invite_code_id` int NOT NULL COMMENT '邀请码 ID',
    `user_id` int NOT NULL COMMENT '注册用户 ID',
    `email` varchar(320) DEFAULT NULL COMMENT '注册邮箱快照',
    `request_ip` varchar(64) DEFAULT NULL COMMENT '注册 IP',
    `used_at` datetime NOT NULL COMMENT '使用时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_registration_invite_usage_user` (`user_id`),
    KEY `idx_registration_invite_usage_code` (`invite_code_id`)
) ENGINE=InnoDB COMMENT='邀请码使用记录';

CREATE TABLE `rule_upload` (
    `id` int NOT NULL AUTO_INCREMENT COMMENT '规则ID',
    `name` varchar(255) DEFAULT NULL COMMENT '规则名称',
    `remark` text COMMENT '备注',
    `create_time` datetime DEFAULT NULL COMMENT '创建时间',
    `update_time` datetime DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`)
) ENGINE=InnoDB COMMENT='上传规则表';

CREATE TABLE `rule_upload_item` (
    `id` int NOT NULL AUTO_INCREMENT COMMENT '规则项ID',
    `rule_upload_id` int DEFAULT NULL COMMENT '规则ID',
    `rule_type` varchar(255) DEFAULT NULL COMMENT '规则类型, simple, regex',
    `rule_expression` varchar(512) DEFAULT NULL COMMENT '规则表达式',
    `match_mode` varchar(32) DEFAULT NULL COMMENT '匹配模式, full, contain',
    `rule_description` text COMMENT '规则描述',
    `create_time` datetime DEFAULT NULL COMMENT '创建时间',
    `update_time` datetime DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`)
) ENGINE=InnoDB COMMENT='上传规则项表';

CREATE TABLE `rule_view` (
    `id` int NOT NULL AUTO_INCREMENT COMMENT '规则ID',
    `name` varchar(255) DEFAULT NULL COMMENT '规则名称',
    `remark` text COMMENT '备注',
    `create_time` datetime DEFAULT NULL COMMENT '创建时间',
    `update_time` datetime DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`)
) ENGINE=InnoDB COMMENT='查看规则表';

CREATE TABLE `rule_view_item` (
    `id` int NOT NULL AUTO_INCREMENT COMMENT '规则项ID',
    `rule_view_id` int DEFAULT NULL COMMENT '规则ID',
    `rule_type` varchar(255) DEFAULT NULL COMMENT '规则类型, simple, regex',
    `rule_expression` varchar(512) DEFAULT NULL COMMENT '规则表达式',
    `match_mode` varchar(32) DEFAULT NULL COMMENT '匹配模式, full, contain',
    `match_type` varchar(32) DEFAULT NULL COMMENT '匹配类型, file, dir, file_dir',
    `rule_description` text COMMENT '规则描述',
    `create_time` datetime DEFAULT NULL COMMENT '创建时间',
    `update_time` datetime DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`)
) ENGINE=InnoDB COMMENT='查看规则项表';

CREATE TABLE `sa_token_data` (
    `key_name` varchar(255) NOT NULL COMMENT 'Sa-Token 数据 key',
    `value_text` longtext COMMENT '序列化后的数据',
    `value_type` varchar(16) NOT NULL COMMENT '数据类型：STRING/OBJECT',
    `expire_time` bigint NOT NULL COMMENT '过期时间戳，单位毫秒；-1 表示永不过期',
    `create_time` datetime NOT NULL COMMENT '创建时间',
    `update_time` datetime NOT NULL COMMENT '更新时间',
    PRIMARY KEY (`key_name`),
    KEY `idx_sa_token_data_expire_time` (`expire_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Sa-Token 会话数据表';

CREATE TABLE `share_link` (
    `id` int NOT NULL AUTO_INCREMENT COMMENT '主键 ID',
    `share_key` varchar(255) NOT NULL COMMENT '分享链接 key',
    `password` varchar(20) DEFAULT NULL COMMENT '分享密码',
    `expire_date` datetime DEFAULT NULL COMMENT '过期时间',
    `storage_key` varchar(255) NOT NULL COMMENT '存储源key',
    `share_path` text NOT NULL COMMENT '分享所在目录',
    `share_item` text NOT NULL COMMENT '分享项目(JSON格式)',
    `create_date` datetime NOT NULL COMMENT '创建时间',
    `share_type` varchar(20) NOT NULL COMMENT '分享类型: FILE/FOLDER/MULTIPLE',
    `user_id` int NOT NULL COMMENT '创建分享的用户ID',
    `download_count` int NOT NULL DEFAULT '0' COMMENT '下载次数',
    `access_count` int NOT NULL DEFAULT '0' COMMENT '访问次数',
    `ignore_folder_password` boolean NOT NULL DEFAULT '0' COMMENT '是否忽略文件夹密码',
    `allow_preview` boolean NOT NULL DEFAULT '0' COMMENT '分享是否允许预览文件内容',
    `allow_download` boolean NOT NULL DEFAULT '0' COMMENT '分享是否显示下载入口',
    `allow_batch_download` boolean NOT NULL DEFAULT '0' COMMENT '分享是否显示批量下载入口',
    `allow_package_download` boolean NOT NULL DEFAULT '0' COMMENT '分享是否显示打包下载入口',
    `demo_slot` varchar(68) DEFAULT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `idx_share_key` (`share_key`),
    UNIQUE KEY `uk_share_link_demo_slot` (`demo_slot`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='文件分享链接表';

CREATE TABLE `short_link` (
    `id` int NOT NULL AUTO_INCREMENT,
    `short_key` varchar(255) DEFAULT NULL COMMENT '短链 key',
    `url` text COMMENT '链接 url',
    `create_date` datetime DEFAULT NULL COMMENT '创建时间',
    `storage_id` int DEFAULT NULL COMMENT '存储源 ID',
    `expire_date` datetime DEFAULT NULL,
    `user_id` int DEFAULT NULL COMMENT '创建用户 ID',
    PRIMARY KEY (`id`),
    KEY `idx_short_link_short_key` (`short_key`),
    KEY `idx_short_link_expire_date` (`expire_date`),
    KEY `idx_short_link_user_id_create_date` (`user_id`, `create_date`)
) ENGINE=InnoDB COMMENT='短链设置';

CREATE TABLE `sso_config` (
    `id` int NOT NULL AUTO_INCREMENT COMMENT '主键 ID',
    `provider` varchar(255) NOT NULL COMMENT '服务商简称',
    `name` varchar(255) NOT NULL COMMENT '名称',
    `icon` text NOT NULL COMMENT '图标, 支持url和base64',
    `client_id` varchar(255) NOT NULL COMMENT 'Client ID',
    `client_secret` varchar(255) NOT NULL COMMENT 'Client Secret',
    `wework_corp_id` varchar(255) DEFAULT NULL COMMENT '企业微信企业 ID',
    `wework_agent_id` varchar(64) DEFAULT NULL COMMENT '企业微信应用 ID',
    `wework_corp_secret` varchar(255) DEFAULT NULL COMMENT '企业微信应用密钥',
    `wework_scope` varchar(32) DEFAULT NULL COMMENT '企业微信授权范围',
    `auth_url` varchar(255) NOT NULL COMMENT '授权端点',
    `token_url` varchar(255) NOT NULL COMMENT 'Token 端点',
    `user_info_url` varchar(255) NOT NULL COMMENT '用户信息端点',
    `scope` varchar(255) NOT NULL COMMENT '授权范围, 可填多个, 用空格隔开',
    `protocol_type` varchar(16) DEFAULT NULL COMMENT '认证协议: OIDC/OAUTH2',
    `issuer` varchar(1000) DEFAULT NULL COMMENT 'OIDC Issuer',
    `discovery_url` varchar(1000) DEFAULT NULL COMMENT 'OIDC Discovery 地址',
    `jwks_url` varchar(1000) DEFAULT NULL COMMENT 'OIDC JWK Set 地址',
    `subject_field` varchar(255) DEFAULT NULL COMMENT 'OAuth2 外部账号唯一 ID 字段',
    `display_name_field` varchar(255) DEFAULT NULL COMMENT '外部显示名称字段',
    `username_field` varchar(255) DEFAULT NULL COMMENT '外部用户名字段',
    `email_field` varchar(255) DEFAULT NULL COMMENT '外部邮箱字段',
    `unbound_policy` varchar(16) NOT NULL DEFAULT 'BIND_ONLY' COMMENT '未绑定账号处理策略',
    `identity_config_confirmed` bit(1) NOT NULL DEFAULT b'0' COMMENT '身份配置是否已确认',
    `enabled` bit(1) NOT NULL COMMENT '服务商是否启用',
    `order_num` int NOT NULL DEFAULT '0' COMMENT '排序字段, 越小越靠前',
    PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='单点登录 (OIDC/OAuth2.0) 配置信息表';

CREATE TABLE `storage_source` (
    `id` int NOT NULL AUTO_INCREMENT,
    `enable` bit(1) DEFAULT NULL COMMENT '使用启用',
    `name` varchar(255) DEFAULT NULL COMMENT '存储源名称',
    `type` varchar(64) DEFAULT NULL COMMENT '存储源类型',
    `search_enable` bit(1) DEFAULT NULL COMMENT '是否开启搜索',
    `order_num` int DEFAULT NULL COMMENT '排序',
    `default_switch_to_img_mode` bit(1) DEFAULT NULL COMMENT '是否默认开启图片模式',
    `remark` text COMMENT '备注',
    `key` varchar(64) DEFAULT NULL COMMENT '存储源别名',
    `enable_file_operator` bit(1) DEFAULT NULL COMMENT '是否启用文件操作',
    `search_mode` varchar(32) DEFAULT NULL COMMENT '搜索模式, 仅从缓存中搜索还是直接搜索',
    `enable_file_anno_operator` bit(1) DEFAULT NULL COMMENT '是否允许匿名进行文件操作',
    `compatibility_readme` bit(1) DEFAULT NULL,
    `gallery_mode` varchar(32) NOT NULL DEFAULT 'OFF' COMMENT '画廊自动切换模式',
    `gallery_auto_ratio` int NOT NULL DEFAULT '70' COMMENT '自动进入画廊的图片占比阈值',
    `gallery_auto_min_image_count` int NOT NULL DEFAULT '3' COMMENT '自动进入画廊的最少图片数量',
    PRIMARY KEY (`id`),
    KEY `idx_storage_source_key` (`key`)
) ENGINE=InnoDB COMMENT='存储源设置';

CREATE TABLE `storage_source_config` (
    `id` int NOT NULL AUTO_INCREMENT,
    `name` varchar(255) DEFAULT NULL COMMENT '存储源属性 name',
    `type` text COMMENT '存储源类型',
    `title` varchar(255) DEFAULT NULL COMMENT '存储源属性名称',
    `storage_id` int DEFAULT NULL COMMENT '存储源 ID',
    `value` text COMMENT '存储源属性 value',
    PRIMARY KEY (`id`)
) ENGINE=InnoDB COMMENT='存储源属性设置';

CREATE TABLE `system_config` (
    `id` int NOT NULL AUTO_INCREMENT,
    `name` varchar(255) DEFAULT NULL COMMENT '系统设置属性 name',
    `value` text COMMENT '系统设置属性 value',
    `title` varchar(255) DEFAULT NULL COMMENT '系统设置属性标题',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_system_config_name` (`name`(191))
) ENGINE=InnoDB COMMENT='系统设置';

CREATE TABLE `thumbnail_storage_setting` (
    `storage_id` int NOT NULL COMMENT '存储源 ID',
    `enabled` bit(1) NOT NULL COMMENT '是否为该存储源生成缩略图',
    PRIMARY KEY (`storage_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='存储源缩略图设置';

CREATE TABLE `user` (
    `id` int NOT NULL AUTO_INCREMENT COMMENT '用户ID',
    `username` varchar(255) DEFAULT NULL COMMENT '用户名',
    `nickname` varchar(255) DEFAULT NULL COMMENT '昵称',
    `email` varchar(320) DEFAULT NULL COMMENT '用户邮箱',
    `email_verified` bit(1) NOT NULL DEFAULT b'0' COMMENT '邮箱是否已验证',
    `password` varchar(255) DEFAULT NULL COMMENT '用户密码',
    `enable` bit(1) DEFAULT NULL COMMENT '是否启用',
    `create_time` datetime DEFAULT NULL COMMENT '创建时间',
    `update_time` datetime DEFAULT NULL COMMENT '更新时间',
    `default_permissions` text COMMENT '默认权限',
    `salt` varchar(32) DEFAULT NULL,
    `password_update_time` datetime DEFAULT NULL COMMENT '密码最后修改时间',
    `password_history` text COMMENT '历史密码(JSON)',
    `pending_email` varchar(255) DEFAULT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_username` (`username`),
    UNIQUE KEY `uk_user_email` (`email`)
) ENGINE=InnoDB COMMENT='用户表';

CREATE TABLE `user_2fa` (
    `id` int NOT NULL AUTO_INCREMENT COMMENT '主键 ID',
    `user_id` int NOT NULL COMMENT '用户ID',
    `secret` varchar(255) NOT NULL COMMENT '2FA 密钥',
    `enabled` bit(1) NOT NULL DEFAULT b'0' COMMENT '是否启用',
    `created_at` datetime NOT NULL COMMENT '创建时间',
    `updated_at` datetime DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `idx_user_2fa_user_id` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户双因素认证表';

CREATE TABLE `user_passkey` (
    `id` int NOT NULL AUTO_INCREMENT COMMENT '主键 ID',
    `user_id` int NOT NULL COMMENT '用户ID',
    `credential_id` varchar(255) NOT NULL COMMENT '凭证ID',
    `public_key_cose` blob NOT NULL COMMENT '公钥(COSE)',
    `sign_count` bigint NOT NULL DEFAULT '0' COMMENT '签名计数',
    `aaguid` varchar(36) DEFAULT NULL COMMENT '设备标识(AAGUID)',
    `device_name` varchar(255) DEFAULT NULL COMMENT '设备名称',
    `transports` varchar(255) DEFAULT NULL COMMENT '传输方式',
    `created_at` datetime NOT NULL COMMENT '创建时间',
    `last_used_at` datetime DEFAULT NULL COMMENT '最后使用时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `idx_user_passkey_credential_id` (`credential_id`),
    KEY `idx_user_passkey_user_id` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户 Passkey 凭证表';

CREATE TABLE `user_preference` (
    `id` int NOT NULL AUTO_INCREMENT COMMENT '主键 ID',
    `user_id` int NOT NULL COMMENT '用户 ID',
    `preference_key` varchar(128) NOT NULL COMMENT '偏好键',
    `preference_value` text NOT NULL COMMENT '偏好值 JSON',
    `create_time` datetime NOT NULL COMMENT '创建时间',
    `update_time` datetime NOT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `idx_user_preference_user_key` (`user_id`, `preference_key`),
    KEY `idx_user_preference_user_id` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户个人偏好表';

CREATE TABLE `user_rule_setting` (
    `id` int NOT NULL AUTO_INCREMENT COMMENT '用户规则设置ID',
    `user_id` int DEFAULT NULL COMMENT '用户ID',
    `upload_rule_allow_mode` varchar(32) DEFAULT NULL COMMENT '上传规则模式, only_allow, only_deny',
    `upload_rule_apply_to_rename` bit(1) DEFAULT NULL COMMENT '上传规则是否应用于重命名',
    `view_rule_allow_mode` varchar(32) DEFAULT NULL COMMENT '查看规则模式, only_allow, only_deny',
    `create_time` datetime DEFAULT NULL COMMENT '创建时间',
    `update_time` datetime DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `idx_user_rule_setting_user_id` (`user_id`)
) ENGINE=InnoDB COMMENT='用户规则设置表';

CREATE TABLE `user_sso_binding` (
    `id` int NOT NULL AUTO_INCREMENT COMMENT '主键 ID',
    `user_id` int NOT NULL COMMENT 'ZFile 用户 ID',
    `sso_config_id` int NOT NULL COMMENT 'SSO 配置 ID',
    `issuer` varchar(1000) DEFAULT NULL COMMENT 'OIDC 已验证 Issuer',
    `subject` varchar(512) NOT NULL COMMENT '外部账号稳定唯一 ID',
    `external_username` varchar(255) DEFAULT NULL COMMENT '外部用户名，仅展示',
    `external_email` varchar(255) DEFAULT NULL COMMENT '外部邮箱，仅展示',
    `display_name` varchar(255) DEFAULT NULL COMMENT '外部显示名称',
    `created_at` datetime NOT NULL COMMENT '绑定时间',
    `updated_at` datetime NOT NULL COMMENT '更新时间',
    `last_login_at` datetime DEFAULT NULL COMMENT '最近登录时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_sso_binding_config_subject` (`sso_config_id`, `subject`),
    UNIQUE KEY `uk_user_sso_binding_user_config` (`user_id`, `sso_config_id`),
    KEY `idx_user_sso_binding_user_id` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户 SSO 外部账号绑定表';

CREATE TABLE `user_storage_source` (
    `id` int NOT NULL AUTO_INCREMENT COMMENT '用户存储源ID',
    `user_id` int DEFAULT NULL COMMENT '用户ID',
    `storage_source_id` int DEFAULT NULL COMMENT '存储源ID',
    `root_path` text COMMENT '根路径',
    `enable` bit(1) DEFAULT NULL COMMENT '是否启用',
    `permissions` text COMMENT '权限列表',
    `proxy_limit_speed` int DEFAULT NULL COMMENT '代理下载限速，单位 KB/s，null 表示继承存储源配置',
    `proxy_upload_limit_speed` int DEFAULT NULL COMMENT '代理上传限速，单位 KB/s，null 表示继承存储源配置',
    PRIMARY KEY (`id`),
    KEY `idx_user_storage_source_user_storage` (`user_id`, `storage_source_id`)
) ENGINE=InnoDB COMMENT='用户存储源表';

CREATE TABLE `user_upload_rule` (
    `id` int NOT NULL AUTO_INCREMENT COMMENT '用户上传规则ID',
    `user_id` int DEFAULT NULL COMMENT '用户ID',
    `rule_upload_id` int DEFAULT NULL COMMENT '规则ID',
    `storage_allow_mode` varchar(32) DEFAULT NULL COMMENT '存储源应用模式, only_allow, only_deny',
    `storage_ids` text COMMENT '存储ID列表',
    `create_time` datetime DEFAULT NULL COMMENT '创建时间',
    `update_time` datetime DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`)
) ENGINE=InnoDB COMMENT='用户上传规则表';

CREATE TABLE `user_view_rule` (
    `id` int NOT NULL AUTO_INCREMENT COMMENT '用户查看规则ID',
    `user_id` int DEFAULT NULL COMMENT '用户ID',
    `rule_view_id` int DEFAULT NULL COMMENT '规则ID',
    `storage_allow_mode` varchar(32) DEFAULT NULL COMMENT '存储源应用模式, only_allow, only_deny',
    `storage_ids` text COMMENT '存储ID列表',
    `create_time` datetime DEFAULT NULL COMMENT '创建时间',
    `update_time` datetime DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (`id`)
) ENGINE=InnoDB COMMENT='用户查看规则表';

INSERT INTO `ldap_config` (`id`, `enabled`, `login_tab_name`, `protocol`, `skip_certificate_verification`, `create_time`) VALUES
    (1, 0, 'LDAP 登录', 'LDAP', 0, CURRENT_TIMESTAMP);

INSERT INTO `mail_config` (`id`, `security_mode`, `connection_timeout_ms`, `read_timeout_ms`, `write_timeout_ms`) VALUES
    (1, 'STARTTLS', 5000, 10000, 10000);

INSERT INTO `mail_template` (`id`, `type`, `subject`, `html_content`, `text_content`) VALUES
    (1, 'REGISTER_CODE', '{{siteName}} 注册验证码', '<!doctype html><html lang="zh-CN"><head><meta charset="UTF-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>注册验证码</title></head><body style="margin:0;padding:0;background:#f4f6f8;color:#333;font-family:-apple-system,BlinkMacSystemFont,''Segoe UI'',Roboto,''Helvetica Neue'',Arial,sans-serif;-webkit-font-smoothing:antialiased"><table role="presentation" width="100%" cellspacing="0" cellpadding="0" border="0" style="width:100%;background:#f4f6f8"><tr><td align="center" style="padding:40px 20px"><table role="presentation" width="560" cellspacing="0" cellpadding="0" border="0" style="width:100%;max-width:560px;background:#fff;border-radius:8px;overflow:hidden;box-shadow:0 4px 12px rgba(0,0,0,.05);text-align:left"><tr><td style="padding:24px 32px;border-bottom:1px solid #eee"><h2 style="margin:0;color:#111827;font-size:22px">{{siteName}}</h2></td></tr><tr><td style="padding:32px"><p style="margin:0 0 16px;color:#4b5563;font-size:16px;line-height:1.6">您好，</p><p style="margin:0 0 24px;color:#4b5563;font-size:15px;line-height:1.6">感谢您注册。您的注册验证码为：</p><div style="margin-bottom:24px;padding:20px;text-align:center;background:#f3f4f6;border:1px dashed #d1d5db;border-radius:6px"><span style="margin-left:8px;color:#2563eb;font-size:32px;font-weight:700;letter-spacing:8px">{{code}}</span></div><p style="margin:0;color:#6b7280;font-size:14px;line-height:1.5">验证码将在 <strong>{{expireMinutes}}</strong> 分钟后失效。请勿将验证码泄露给他人。</p></td></tr><tr><td style="padding:20px 32px;background:#f9fafb;border-top:1px solid #eee"><p style="margin:0;color:#9ca3af;font-size:12px;line-height:1.5">如非本人操作，说明有人误输入了您的邮箱，请直接忽略此邮件，您的账号非常安全。</p></td></tr></table></td></tr></table></body></html>', '{{siteName}} 注册验证码：{{code}}。验证码将在 {{expireMinutes}} 分钟后失效。如非本人操作，请忽略此邮件。'),
    (2, 'EMAIL_BIND_CODE', '{{siteName}} 邮箱绑定验证码', '<!doctype html><html lang="zh-CN"><head><meta charset="UTF-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>邮箱绑定验证码</title></head><body style="margin:0;padding:0;background:#f4f6f8;color:#333;font-family:-apple-system,BlinkMacSystemFont,''Segoe UI'',Roboto,''Helvetica Neue'',Arial,sans-serif"><table role="presentation" width="100%" cellspacing="0" cellpadding="0" border="0" style="width:100%;background:#f4f6f8"><tr><td align="center" style="padding:40px 20px"><table role="presentation" width="560" cellspacing="0" cellpadding="0" border="0" style="width:100%;max-width:560px;background:#fff;border-radius:8px;overflow:hidden;box-shadow:0 4px 12px rgba(0,0,0,.05);text-align:left"><tr><td style="padding:24px 32px;border-bottom:1px solid #eee"><h2 style="margin:0;color:#111827;font-size:22px">{{siteName}}</h2></td></tr><tr><td style="padding:32px"><p style="margin:0 0 16px;color:#4b5563;font-size:16px;line-height:1.6">您好，</p><p style="margin:0 0 24px;color:#4b5563;font-size:15px;line-height:1.6">您正在绑定或更换账号邮箱，请使用以下验证码完成验证：</p><div style="margin-bottom:24px;padding:20px;text-align:center;background:#f3f4f6;border:1px dashed #d1d5db;border-radius:6px"><span style="margin-left:8px;color:#2563eb;font-size:32px;font-weight:700;letter-spacing:8px">{{code}}</span></div><p style="margin:0;color:#6b7280;font-size:14px;line-height:1.5">验证码将在 <strong>{{expireMinutes}}</strong> 分钟后失效。请勿将验证码泄露给他人。</p></td></tr><tr><td style="padding:20px 32px;background:#f9fafb;border-top:1px solid #eee"><p style="margin:0;color:#9ca3af;font-size:12px;line-height:1.5">如非本人操作，请立即检查账号安全并忽略此邮件。</p></td></tr></table></td></tr></table></body></html>', '{{siteName}} 邮箱绑定验证码：{{code}}。验证码将在 {{expireMinutes}} 分钟后失效，请勿泄露。如非本人操作，请检查账号安全并忽略此邮件。'),
    (3, 'PASSWORD_RESET_CODE', '{{siteName}} 密码重置验证码', '<!doctype html><html lang="zh-CN"><head><meta charset="UTF-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>密码重置验证码</title></head><body style="margin:0;padding:0;background:#f4f6f8;color:#333;font-family:-apple-system,BlinkMacSystemFont,''Segoe UI'',Roboto,''Helvetica Neue'',Arial,sans-serif"><table role="presentation" width="100%" cellspacing="0" cellpadding="0" border="0" style="width:100%;background:#f4f6f8"><tr><td align="center" style="padding:40px 20px"><table role="presentation" width="560" cellspacing="0" cellpadding="0" border="0" style="width:100%;max-width:560px;background:#fff;border-radius:8px;overflow:hidden;box-shadow:0 4px 12px rgba(0,0,0,.05);text-align:left"><tr><td style="padding:24px 32px;border-bottom:1px solid #eee"><h2 style="margin:0;color:#111827;font-size:22px">{{siteName}}</h2></td></tr><tr><td style="padding:32px"><p style="margin:0 0 16px;color:#4b5563;font-size:16px;line-height:1.6">您好，</p><p style="margin:0 0 24px;color:#4b5563;font-size:15px;line-height:1.6">我们收到了重置账号密码的请求，请使用以下验证码继续操作：</p><div style="margin-bottom:24px;padding:20px;text-align:center;background:#f3f4f6;border:1px dashed #d1d5db;border-radius:6px"><span style="margin-left:8px;color:#dc2626;font-size:32px;font-weight:700;letter-spacing:8px">{{code}}</span></div><p style="margin:0;color:#6b7280;font-size:14px;line-height:1.5">验证码将在 <strong>{{expireMinutes}}</strong> 分钟后失效。请勿将验证码泄露给他人。</p></td></tr><tr><td style="padding:20px 32px;background:#f9fafb;border-top:1px solid #eee"><p style="margin:0;color:#9ca3af;font-size:12px;line-height:1.5">如非本人操作，说明可能有人正在尝试访问您的账号，请忽略此邮件并检查账号安全。</p></td></tr></table></td></tr></table></body></html>', '{{siteName}} 密码重置验证码：{{code}}。验证码将在 {{expireMinutes}} 分钟后失效，请勿泄露。如非本人操作，请忽略此邮件并检查账号安全。'),
    (4, 'LOGIN_CODE', '{{siteName}} 登录验证码', '<p>您正在登录 {{siteName}}。本次登录验证码为 <strong>{{code}}</strong>，{{expireMinutes}} 分钟内有效。</p><p>请勿将验证码转发给他人。</p>', '您正在登录 {{siteName}}。验证码为 {{code}}，{{expireMinutes}} 分钟内有效。请勿将验证码转发给他人。');

INSERT INTO `permission_template` (`id`, `name`, `permissions`, `create_time`, `update_time`) VALUES
    (1, '只读不可下载', 'preview', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    (2, '只读可下载', 'preview,download', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    (3, '上传下载', 'preview,download,upload,newFolder,rename,uploadOverwrite', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    (4, '完全控制', 'preview,download,upload,newFolder,newFile,textEdit,onlyOfficeEdit,batchDownload,packageDownload,copyDownloadLink,rename,copy,move,delete,search,generateLink,generateShortLink,customShortLinkKey,createShareLink,customShareKey,uploadOverwrite', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    (5, '分享专用', 'preview,download,generateLink,createShareLink', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

INSERT INTO `system_config` (`id`, `name`, `value`, `title`) VALUES
    (1, 'fileClickMode', 'dbclick', '默认文件点击模式'),
    (2, 'authCode', NULL, '授权码'),
    (3, 'maxFileUploads', '5', '最大同时上传文件数'),
    (4, 'onlyOfficeUrl', 'https://office.zfile.vip', 'onlineOffice 地址'),
    (5, 'webdavEnable', 'false', '启用 WebDAV 服务'),
    (6, 'webdavProxy', 'true', '是否启用 WebDAV 服务器中转下载'),
    (10, 'maxShowSize', '1000', '默认最大显示文件数'),
    (11, 'loadMoreSize', '50', '每次加载更多文件数'),
    (12, 'siteHomeName', '首页', '站点 Home 名称'),
    (13, 'siteHomeLogo', NULL, '站点 Home Logo'),
    (14, 'siteHomeLogoLink', '/', '站点 Logo 打开链接'),
    (15, 'siteHomeLogoTargetMode', '_blank', '站点 Logo 链接打开方式'),
    (16, 'defaultSortField', 'name', '默认排序字段'),
    (17, 'defaultSortOrder', 'asc', '默认排序字段'),
    (18, 'linkLimitSecond', '3600', '限制直链下载秒数'),
    (19, 'linkDownloadLimit', '10000', '限制直链下载次数'),
    (20, 'faviconUrl', NULL, '网站 favicon 图标地址'),
    (21, 'linkExpireTimes', '[{ "value": 1, "unit": "d", "seconds": 86400 }]', '短链过期时间设置'),
    (22, 'defaultSavePwd', 'false', '是否默认记住密码'),
    (23, 'onlyOfficeSecret', NULL, 'OnlyOffice Secret，用于生成 JWT Token'),
    (25, 'accessIpBlocklist', NULL, 'ip 黑名单'),
    (26, 'accessUaBlocklist', NULL, 'ua 黑名单'),
    (29, 'siteAdminLogoTargetMode', '_blank', '管理员页面点击 Logo 回到首页打开方式'),
    (30, 'siteAdminVersionOpenChangeLog', 'true', '管理员页面点击版本号打开更新日志'),
    (32, 'loginLogMode', 'ignoreAllPwd', '登录日志模式'),
    (33, 'mobileLayout', 'full', '移动端布局'),
    (34, 'customOfficeSuffix', 'doc,docx,csv,xls,xlsx,ppt,pptx,xlsm', 'Office 预览类型'),
    (35, 'guestIndexHtml', '', '匿名用户首页显示内容'),
    (36, 'mobileFileClickMode', 'dbclick', '移动端默认文件点击模式'),
    (37, 'forceBackendAddress', '', '强制后端地址'),
    (38, 'kkFileViewUrl', '', 'kkFileView 地址'),
    (39, 'customKkFileViewSuffix', '3dm,3ds,3mf,7z,bim,bpmn,brep,cf2,dcm,dng,doc,docx,dot,dotm,dotx,dps,drawio,dwf,dwfx,dwg,dwt,dxf,emf,eml,eps,et,ett,fbx,fcstd,flv,fodt,fods,glb,gltf,gzip,ifc,iges,jar,jfif,jpg,js,md,mkv,mov,mp3,mp4,mpeg,mpg,obj,odp,ods,odt,ofd,off,ogg,otp,ots,ott,pages,pdf,php,plt,ply,png,ppt,pptx,psd,py,rar,rm,rmvb,rtf,six,stl,step,svg,swf,tar,tga,tif,tiff,tsv,txt,vsd,vsdx,wav,webm,webp,wmf,wmv,wps,wpt,wrl,xla,xlam,xls,xlsm,xlsx,xlt,xltm,xmind,xml,zip', 'kkFileView 预览类型'),
    (40, 'kkFileViewOpenMode', 'iframe', 'kkFileView 预览方式'),
    (42, 'secureLoginEntry', NULL, '安全登录入口'),
    (43, 'enableNormalDownloadConfirm', 'true', '普通下载是否启用确认弹窗'),
    (44, 'enablePackageDownloadConfirm', 'true', '打包下载是否启用确认弹窗'),
    (45, 'enableBatchDownloadConfirm', 'true', '批量下载是否启用确认弹窗'),
    (46, 'tusStoragePath', '', 'tus 上传缓存存储路径'),
    (47, 'tusUploadExpiration', '86400000', 'tus 上传会话过期时间（毫秒）'),
    (48, 'tusChunkSize', '41943040', 'tus 上传分片大小（字节）'),
    (49, 'tusMaxUploadSize', '10737418240', 'tus 单文件最大上传大小（字节）'),
    (50, 'folderClickMode', 'dbclick', '默认文件夹点击模式'),
    (51, 'mobileFolderClickMode', 'dbclick', '移动端默认文件夹点击模式'),
    (52, 'actionMode', 'context', 'PC 端操作菜单模式'),
    (53, 'mobileActionMode', 'both', '移动端操作菜单模式'),
    (54, 'icpLink', 'https://beian.miit.gov.cn', '备案跳转地址'),
    (55, 'sessionExpireOptions', '[0, 60, 1440, 10080, 43200, -1]', '会话有效期可选项'),
    (56, 'sessionExpireDefault', '10080', '默认会话有效期'),
    (57, 'passkeyEnable', 'false', '是否启用 Passkey 登录'),
    (58, 'passkeyAutoLogin', 'false', '登录页是否自动启用 Passkey（Conditional UI）'),
    (59, 'twoFactorEnable', 'true', '是否启用双因素认证功能'),
    (60, 'adminLoginRedirect', '', '管理员登录后跳转地址'),
    (61, 'recordDirectLinkDownloadLog', 'true', '是否记录直链下载日志'),
    (62, 'recordFrontendDownloadLog', 'true', '是否记录前端下载日志（文件列表、分享页下载）'),
    (63, 'recordPreviewLog', 'false', '是否记录预览日志'),
    (64, 'onedriveChunkSize', '10485760', 'OneDrive 上传分片大小'),
    (65, 's3ChunkSize', '5242880', 'S3 上传分片大小'),
    (66, 'upyunChunkSize', '5242880', '又拍云上传分片大小'),
    (67, 'previewerPriority', '{"video":0,"audio":0,"image":0,"pdf":0,"text":1,"office":2,"three3d":3,"kkfileview":4}', '预览器优先级'),
    (68, 'siteName', NULL, '站点名称'),
    (72, 'customCss', NULL, '自定义 CSS'),
    (73, 'customJs', NULL, '自定义 JS (可用于统计代码)'),
    (74, 'tableSize', 'small', '表格大小'),
    (76, 'announcement', NULL, '网站公告'),
    (77, 'showAnnouncement', 'true', '是否显示网站公告'),
    (78, 'layout', 'full', '页面布局'),
    (80, 'showShortLink', 'true', '是否显示短链'),
    (81, 'showPathLink', 'true', '是否显示路径直链'),
    (82, 'installed', 'false', '是否已初始化安装'),
    (84, 'icp', NULL, 'ICP 备案号'),
    (85, 'customVideoSuffix', 'mp4,webm,m3u8,mkv', '自定义视频文件后缀格式'),
    (86, 'customImageSuffix', 'gif,jpg,jpeg,png,bmp,webp,ico,svg,avif', '自定义图像文件后缀格式'),
    (87, 'customAudioSuffix', 'mp3,wav,ogg,aac,flac,m4a', '自定义音频文件后缀格式'),
    (88, 'customTextSuffix', 'txt,md,log,json,xml,yml,yaml,toml,ini,properties,html,css,scss,sass,less,js,ts,py,java,kt,go,rs,c,cpp,h,php,rb,sh,bat,sql,gitignore', '自定义文本文件后缀格式'),
    (89, 'directLinkPrefix', 'directlink', '直链前缀地址'),
    (90, 'refererType', 'off', '直链 Referer 防盗链类型'),
    (91, 'refererAllowEmpty', 'true', '直链 Referer 是否允许为空'),
    (92, 'refererValue', NULL, '直链 Referer 值'),
    (96, 'frontDomain', NULL, '前端域名，前后端分离情况下需要配置'),
    (97, 'showLogin', 'true', '是否在前台显示登陆按钮'),
    (98, 'rsaHexKey', NULL, 'RSA 算法 HEX 格式密钥'),
    (99, 'dnsMode', 'system', 'DNS 模式'),
    (100, 'customDnsServer', NULL, '自定义 DNS 地址'),
    (101, 'dnsLastCheckTime', NULL, '最近一次 DNS 检测时间戳'),
    (102, 'dnsLastCheckStatus', 'unknown', '最近一次 DNS 检测状态'),
    (103, 'dnsLastCheckMessage', '尚未检测', '最近一次 DNS 检测摘要'),
    (104, 'dnsLastCheckDetails', NULL, '最近一次 DNS 检测详情'),
    (105, 'loginCaptchaMode', NULL, '登录图片验证码模式'),
    (106, 'loginCaptchaFailThreshold', '3', '登录图片验证码失败次数阈值'),
    (107, 'loginCaptchaResetWindowMinutes', '10', '登录图片验证码重置窗口（分钟）'),
    (108, 'loginIpLockEnabled', 'false', '是否启用 IP 登录锁定'),
    (109, 'loginIpFailThreshold', '5', 'IP 登录失败次数阈值'),
    (110, 'loginIpFailWindowMinutes', '10', 'IP 登录失败统计窗口（分钟）'),
    (111, 'loginIpLockMinutes', '15', 'IP 登录锁定时长（分钟）'),
    (112, 'guestHomepageMode', 'default', '访客首页模式'),
    (113, 'guestHomepageTitle', NULL, '访客首页标题'),
    (114, 'guestHomepageMessage', NULL, '访客首页文本内容'),
    (115, 'guestHomepageShowLoginButton', 'true', '访客首页是否显示登录按钮'),
    (116, 'loginTurnstileEnable', 'false', '是否启用登录 Turnstile 校验'),
    (117, 'loginTurnstileSiteKey', '', '登录 Turnstile Site Key'),
    (118, 'loginTurnstileSecretKey', '', '登录 Turnstile Secret Key'),
    (119, 'uploadIgnorePatterns', '.DS_Store
Thumbs.db
desktop.ini
._*', '上传忽略文件规则'),
    (120, 'folderFirst', 'true', '文件夹始终排在文件前面'),
    (121, 'guestHomepageScope', 'fileHome', '访客首页策略作用范围'),
    (123, 'auditLogEnabled', 'true', '是否启用审计日志'),
    (124, 'auditLogRetentionDays', '90', '审计日志保留天数'),
    (125, 'auditLogDisabledTypes', '[]', '禁用的审计日志类型'),
    (126, 'auditLogDisabledActions', '[]', '禁用的审计日志动作'),
    (128, 'customClientIpHeaders', 'CF-Connecting-IP
EO-Connecting-IP
True-Client-IP
X-Forwarded-For
X-Real-IP
Proxy-Client-IP
WL-Proxy-Client-IP
HTTP_CLIENT_IP
HTTP_X_FORWARDED_FOR', '自定义客户端真实 IP 请求头'),
    (129, 'showFolderPasswordBadge', 'true', '是否显示密码文件夹锁图标'),
    (130, 'onlyOfficeHistoryEnabled', 'false', 'OnlyOffice 文档历史总开关'),
    (131, 'onlyOfficeHistoryDirName', '.zfile-history', 'OnlyOffice 历史目录名'),
    (132, 'onlyOfficeHistoryDirVisible', 'false', 'OnlyOffice 历史目录是否在文件列表可见'),
    (133, 'onlyOfficeHistoryRetentionVersions', '20', 'OnlyOffice 历史每文档保留版本数'),
    (134, 'onlyOfficeHistoryRetentionDays', '90', 'OnlyOffice 历史保留天数（0 表示不限）'),
    (135, 'loginShowIcp', 'true', '登录页是否显示备案号'),
    (136, 'passwordMinStrength', '3', '密码最低强度'),
    (137, 'passwordExpireDays', '0', '密码过期天数'),
    (138, 'passwordHistoryCount', '3', '密码历史不可重复次数'),
    (139, 'passwordMinLength', '8', '密码最少位数'),
    (140, 'dnsLoginNotifyDisabled', 'false', 'DNS 登录提醒开关'),
    (141, 'shareExpireOptions', '[-1, 10080, 43200, -2]', '分享有效期可选项'),
    (142, 'shareExpireDefault', '10080', '默认分享有效期'),
    (143, 'dashboardSectionOrder', '["kpi","monitor","security","download","mounts","build","dns"]', '仪表盘区块排序'),
    (144, 'monitorEwmaEnabled', 'false', '监控图平滑(EWMA)开关'),
    (145, 'downloadTrendHideEmpty', 'false', '下载趋势隐藏空值'),
    (146, 'downloadTrendSmooth', 'true', '下载趋势曲线平滑'),
    (147, 'recordShortLinkDownloadLog', 'true', '是否记录短链下载日志'),
    (148, 'recordProxyDownloadLog', 'true', '是否记录代理下载日志'),
    (149, 'favoriteEnabled', 'true', '是否启用文件收藏功能'),
    (150, 'loginPasswordRsaPublicKey', '', '登录密码传输 RSA 公钥'),
    (151, 'loginPasswordRsaPrivateKey', '', '登录密码传输 RSA 私钥'),
    (152, 'registrationEnabled', 'false', '是否允许用户自主注册'),
    (153, 'registrationEmailVerificationEnabled', 'false', '注册是否需要邮箱验证'),
    (154, 'registrationInviteRequired', 'false', '注册是否需要邀请码'),
    (155, 'registrationImageCaptchaEnabled', 'false', '注册是否启用图片验证码'),
    (156, 'registrationTurnstileEnabled', 'false', '注册是否启用 Cloudflare Turnstile'),
    (157, 'registrationTurnstileSiteKey', '', '注册 Cloudflare Turnstile Site Key'),
    (158, 'registrationTurnstileSecretKey', '', '注册 Cloudflare Turnstile Secret Key'),
    (159, 'registrationEmailCodeExpireMinutes', '10', '注册邮箱验证码有效期（分钟）'),
    (160, 'registrationEmailCodeResendSeconds', '60', '注册邮箱验证码重发间隔（秒）'),
    (161, 'rootViewMode', 'all', '首页视图模式'),
    (162, 'passwordResetEnabled', 'false', '是否允许用户通过邮箱找回密码'),
    (163, 'proxyTestTargetUrl', 'https://www.google.com/generate_204', '网络代理连通性测试目标地址'),
    (164, 'proxyTestConnectTimeoutSecond', '5', '网络代理连通性测试连接超时秒数'),
    (165, 'proxyTestReadTimeoutSecond', '10', '网络代理连通性测试响应超时秒数'),
    (166, 'trustedProxyCidrs', '0.0.0.0/0
::/0', '可信代理 IP/CIDR'),
    (167, 'loginCopyright', '© {{year}} ZFile. All rights reserved.', '登录页版权信息'),
    (168, 'homeCopyright', 'Powered by [ZFile](https://github.com/zfile-dev/zfile)', '首页版权信息'),
    (169, 'loginCustomCss', '', '登录页自定义 CSS'),
    (170, 'loginCustomJs', '', '登录页自定义 JS'),
    (171, 'adminCustomCss', '', '管理后台自定义 CSS'),
    (172, 'adminCustomJs', '', '管理后台自定义 JS'),
    (173, 'allowActiveContentPreview', 'false', '是否允许在线预览可执行内容（HTML/SVG 等）'),
    (174, 'legacyAccessRulesHidden', 'false', '隐藏旧版规则入口'),
    (175, 'newAccessRulesActive', 'false', '启用新版访问规则'),
    (176, 'kkFileViewShowNewTabButton', 'true', 'kkFileView 弹窗显示新标签按钮'),
    (177, 'headerLayout', 'dual', '前台页头布局'),
    (178, 'kkFileViewAccessKey', '', 'kkFileView 实例访问密钥'),
    (179, 'kkFileViewWatermarkEnabled', 'false', '启用 kkFileView 动态水印'),
    (180, 'kkFileViewWatermarkText', '{siteName} · {username} · {time}', 'kkFileView 动态水印模板'),
    (181, 'shareAllowAnonymous', 'true', '分享允许匿名访问'),
    (182, 'thumbnailEnabled', 'true', '缩略图服务端生成总开关'),
    (183, 'thumbnailFormats', '["JPEG","PNG","GIF","BMP","WEBP","AVIF","HEIC","TIFF"]', '生成缩略图的源文件格式'),
    (184, 'thumbnailMaxEdge', '480', '缩略图长边像素'),
    (185, 'thumbnailImageMinSizeKb', '64', '小于该大小（KB）的图片直接显示原图，0 表示全部生成缩略图'),
    (186, 'thumbnailImageMaxSizeMb', '20', '图片缩略图源文件上限（MB）'),
    (187, 'thumbnailPdfMaxSizeMb', '20', 'PDF 缩略图源文件上限（MB）'),
    (188, 'thumbnailMaxConcurrency', '2', '图片和视频缩略图最大同时生成数'),
    (189, 'thumbnailCacheMaxSizeMb', '1024', '缩略图缓存空间上限（MB）'),
    (190, 'thumbnailCachePath', '', '缩略图缓存目录，为空时使用数据目录下的默认目录'),
    (191, 'thumbnailVideoSeekPercent', '10', '视频缩略图取帧位置（时长百分比）'),
    (192, 'thumbnailVideoMaxResolution', '2160', '视频缩略图分辨率上限（短边像素），0 表示不限制'),
    (193, 'thumbnailTimeoutSeconds', '30', '单个缩略图生成时限（秒）'),
    (194, 'passwordChangeLogoutSessions', 'true', '修改密码后注销其他会话'),
    (195, 'dirCacheMaxMemoryMb', '256', '目录缓存内存上限（MB）'),
    (196, 'dirCacheRefreshIntervalSeconds', '10', '目录缓存手动刷新间隔（秒）'),
    (197, 'dirCacheDefaultTtlSeconds', '1800', '新启用目录缓存的存储源默认过期时间（秒）'),
    (198, 'fileTreeEnabled', 'true', '启用前台目录树'),
    (199, 'emailLoginEnabled', 'false', '是否允许用户通过邮箱验证码登录'),
    (200, 'mcpEnabled', 'false', '启用 MCP 服务'),
    (201, 'mcpScopes', '["file:read","admin:read"]', 'MCP 已启用的功能分档'),
    (202, 'autoLoadMore', 'false', '滚动到底部自动加载'),
    (203, 'onlyOfficeCallbackBaseUrl', '', 'OnlyOffice 安全回调地址');

INSERT INTO `user` (`id`, `username`, `nickname`, `email_verified`, `enable`, `create_time`, `update_time`, `default_permissions`) VALUES
    (-1, 'ldap-template', 'LDAP 新用户默认权限', 0, 1, CURRENT_TIMESTAMP, NULL, ''),
    (1, NULL, '管理员', 0, 1, CURRENT_TIMESTAMP, NULL, 'createShareLink,customShareKey,customShortLinkKey,uploadActiveContent,refreshDirCache,clearDirCache,setDirCacheRule'),
    (2, 'guest', '匿名用户', 0, 1, CURRENT_TIMESTAMP, NULL, NULL),
    (3, 'template', '虚拟新用户', 0, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, NULL);

-- 自增列直接插入 0 会分配新 ID，模板用户必须保留 ID 0。
UPDATE `user` SET `id` = 0 WHERE `id` = 3;
