CREATE TABLE rule_view
(
    id                  INT AUTO_INCREMENT PRIMARY KEY COMMENT '规则ID',
    name                VARCHAR(255) NULL COMMENT '规则名称',
    remark              TEXT NULL COMMENT '备注',
    create_time         DATETIME NULL COMMENT '创建时间',
    update_time         DATETIME NULL COMMENT '更新时间'
) COMMENT '查看规则表';

CREATE TABLE rule_view_item
(
    id                  INT AUTO_INCREMENT PRIMARY KEY COMMENT '规则项ID',
    rule_view_id        INT NULL COMMENT '规则ID',
    rule_type           VARCHAR(255) NULL COMMENT '规则类型, simple, regex',
    rule_expression     VARCHAR(512) NULL COMMENT '规则表达式',
    match_mode          VARCHAR(32) NULL COMMENT '匹配模式, full, contain',
    match_type          VARCHAR(32) NULL COMMENT '匹配类型, file, dir, file_dir',
    rule_description    TEXT NULL COMMENT '规则描述',
    create_time         DATETIME NULL COMMENT '创建时间',
    update_time         DATETIME NULL COMMENT '更新时间'
) COMMENT '查看规则项表';

CREATE TABLE rule_upload
(
    id                  INT AUTO_INCREMENT PRIMARY KEY COMMENT '规则ID',
    name                VARCHAR(255) NULL COMMENT '规则名称',
    remark              TEXT NULL COMMENT '备注',
    create_time         DATETIME NULL COMMENT '创建时间',
    update_time         DATETIME NULL COMMENT '更新时间'
) COMMENT '上传规则表';

CREATE TABLE rule_upload_item
(
    id                  INT AUTO_INCREMENT PRIMARY KEY COMMENT '规则项ID',
    rule_upload_id      INT NULL COMMENT '规则ID',
    rule_type           VARCHAR(255) NULL COMMENT '规则类型, simple, regex',
    rule_expression     VARCHAR(512) NULL COMMENT '规则表达式',
    match_mode          VARCHAR(32) NULL COMMENT '匹配模式, full, contain',
    rule_description    TEXT NULL COMMENT '规则描述',
    create_time         DATETIME NULL COMMENT '创建时间',
    update_time         DATETIME NULL COMMENT '更新时间'
) COMMENT '上传规则项表';

CREATE TABLE user_rule_setting
(
    id                          INT AUTO_INCREMENT PRIMARY KEY COMMENT '用户规则设置ID',
    user_id                     INT NULL COMMENT '用户ID',
    upload_rule_allow_mode      VARCHAR(32) NULL COMMENT '上传规则模式, only_allow, only_deny',
    upload_rule_apply_to_rename BIT NULL COMMENT '上传规则是否应用于重命名',
    view_rule_allow_mode        VARCHAR(32) NULL COMMENT '查看规则模式, only_allow, only_deny',
    create_time                 DATETIME NULL COMMENT '创建时间',
    update_time                 DATETIME NULL COMMENT '更新时间'
) COMMENT '用户规则设置表';

CREATE TABLE user_upload_rule
(
    id                  INT AUTO_INCREMENT PRIMARY KEY COMMENT '用户上传规则ID',
    user_id             INT NULL COMMENT '用户ID',
    rule_upload_id      INT NULL COMMENT '规则ID',
    storage_allow_mode  VARCHAR(32) NULL COMMENT '存储源应用模式, only_allow, only_deny',
    storage_ids         TEXT NULL COMMENT '存储ID列表',
    create_time         DATETIME NULL COMMENT '创建时间',
    update_time         DATETIME NULL COMMENT '更新时间'
) COMMENT '用户上传规则表';

CREATE TABLE user_view_rule
(
    id                  INT AUTO_INCREMENT PRIMARY KEY COMMENT '用户查看规则ID',
    user_id             INT NULL COMMENT '用户ID',
    rule_view_id        INT NULL COMMENT '规则ID',
    storage_allow_mode  VARCHAR(32) NULL COMMENT '存储源应用模式, only_allow, only_deny',
    storage_ids         TEXT NULL COMMENT '存储ID列表',
    create_time         DATETIME NULL COMMENT '创建时间',
    update_time         DATETIME NULL COMMENT '更新时间'
) COMMENT '用户查看规则表';