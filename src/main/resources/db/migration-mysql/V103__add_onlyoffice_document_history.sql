create table if not exists onlyoffice_document
(
    id              bigint auto_increment primary key,
    storage_id      int           not null comment '存储源 ID',
    full_path       varchar(1024) not null comment '文件完整路径（展示/反查）',
    full_path_hash  char(64)      character set ascii collate ascii_bin not null comment '完整路径 sha256',
    current_version int           not null default 0 comment '当前版本号',
    last_saved_at   datetime      null comment '最近保存时间',
    created_at      datetime      not null comment '创建时间',
    updated_at      datetime      not null comment '更新时间'
) comment 'OnlyOffice 文档元数据';
create unique index uk_oo_doc_storage_hash on onlyoffice_document(storage_id, full_path_hash);
create index idx_oo_doc_storage_path on onlyoffice_document(storage_id, full_path(191));

create table if not exists onlyoffice_document_version
(
    id                  bigint auto_increment primary key,
    document_id         bigint        not null comment '文档 ID',
    version             int           not null comment '版本号',
    ds_key              varchar(255)  character set ascii collate ascii_bin null comment '该版本 DS key 快照',
    snapshot_path       varchar(1024) not null comment '快照文件相对路径',
    changes_path        varchar(1024) null comment 'changes.zip 相对路径，baseline 为空',
    server_version      varchar(64)   character set ascii collate ascii_bin not null default '' comment 'DS serverVersion，无则为空串',
    saved_at            datetime      not null comment '版本保存时间',
    last_editor_user_id int           null comment '最后编辑者用户 ID',
    editors_json        text          null comment '全部协同编辑者 JSON',
    size_bytes          bigint        not null default 0 comment '快照字节数',
    source_version      int           null comment 'restore 来源版本，非 restore 为空',
    state               varchar(16)   not null comment '状态 READY/FAILED'
) comment 'OnlyOffice 文档版本';
create unique index uk_oo_ver_doc_version on onlyoffice_document_version(document_id, version);
create index idx_oo_ver_doc_saved on onlyoffice_document_version(document_id, saved_at);
create index idx_oo_ver_saved on onlyoffice_document_version(saved_at);

create table if not exists onlyoffice_callback_operation
(
    id              bigint auto_increment primary key,
    document_id     bigint       not null comment '文档 ID',
    callback_key    varchar(255) character set ascii collate ascii_bin not null comment 'DS callback key',
    server_version  varchar(64)  character set ascii collate ascii_bin not null default '' comment 'DS serverVersion，无则为空串',
    callback_status int          not null comment 'callback 状态 2/3/6/7',
    operation_type  varchar(16)  not null comment '操作类型 SAVE/FORCE_SAVE/RESTORE/BASELINE',
    state           varchar(16)  not null comment '状态 PROCESSING/READY/FAILED',
    error_message   text         null comment '失败信息',
    created_at      datetime     not null comment '创建时间',
    updated_at      datetime     not null comment '更新时间'
) comment 'OnlyOffice callback 幂等操作记录';
create unique index uk_oo_op_dedup on onlyoffice_callback_operation(document_id, callback_key, server_version, callback_status);
create index idx_oo_op_doc on onlyoffice_callback_operation(document_id);

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'onlyOfficeHistoryEnabled', 'OnlyOffice 文档历史总开关', 'false' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'onlyOfficeHistoryEnabled');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'onlyOfficeHistoryDirName', 'OnlyOffice 历史目录名', '.zfile-history' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'onlyOfficeHistoryDirName');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'onlyOfficeHistoryDirVisible', 'OnlyOffice 历史目录是否在文件列表可见', 'false' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'onlyOfficeHistoryDirVisible');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'onlyOfficeHistoryRetentionVersions', 'OnlyOffice 历史每文档保留版本数', '20' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'onlyOfficeHistoryRetentionVersions');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'onlyOfficeHistoryRetentionDays', 'OnlyOffice 历史保留天数（0 表示不限）', '90' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'onlyOfficeHistoryRetentionDays');
