create table rule_view
(
    id                  integer
        primary key autoincrement,
    name                varchar(255), -- 规则名称
    remark              text,         -- 备注
    create_time         datetime,
    update_time         datetime
);

create table rule_view_item
(
    id                  integer
        primary key autoincrement,
    rule_view_id        integer,
    rule_type           varchar(255), -- 规则类型, simple, regex
    rule_expression     varchar(512), -- 规则表达式
    match_mode          varchar(32),  -- 匹配模式, full, contain
    match_type          varchar(32),  -- 匹配类型, file, dir, file_dir
    rule_description    text,         -- 规则描述
    create_time         datetime,
    update_time         datetime
);

create table rule_upload
(
    id                  integer
        primary key autoincrement,
    name                varchar(255), -- 规则名称
    remark              text,         -- 备注
    create_time         datetime,
    update_time         datetime
);

create table rule_upload_item
(
    id                  integer
        primary key autoincrement,
    rule_upload_id      integer,
    rule_type           varchar(255), -- 规则类型, simple, regex
    rule_expression     varchar(512), -- 规则表达式
    match_mode          varchar(32),  -- 匹配模式, full, contain
    rule_description    text,         -- 规则描述
    create_time         datetime,
    update_time         datetime
);


create table user_rule_setting
(
    id                          integer
        primary key autoincrement,
    user_id                     integer,
    upload_rule_allow_mode      varchar(32),  -- 上传规则模式, only_allow, only_deny
    upload_rule_apply_to_rename bit,          -- 上传规则是否应用于重命名
    view_rule_allow_mode        varchar(32),  -- 查看规则模式, only_allow, only_deny
    create_time                 datetime,
    update_time                 datetime
);

create table user_upload_rule
(
    id                  integer
        primary key autoincrement,
    user_id             integer,
    rule_upload_id      integer,
    storage_allow_mode  varchar(32),  -- 存储源应用模式, only_allow, only_deny
    storage_ids         text,         -- 存储 ID 列表
    create_time         datetime,
    update_time         datetime
);

create table user_view_rule
(
    id                  integer
        primary key autoincrement,
    user_id             integer,
    rule_view_id        integer,
    storage_allow_mode  varchar(32),  -- 存储源应用模式, only_allow, only_deny
    storage_ids         text,         -- 存储 ID 列表
    create_time         datetime,
    update_time         datetime
);