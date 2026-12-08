create table if not exists onlyoffice_document
(
    id              integer primary key autoincrement,
    storage_id      integer       not null,
    full_path       varchar(1024) not null,
    full_path_hash  char(64)      not null,
    current_version integer       not null default 0,
    last_saved_at   datetime      null,
    created_at      datetime      not null,
    updated_at      datetime      not null
);
create unique index if not exists uk_oo_doc_storage_hash on onlyoffice_document(storage_id, full_path_hash);
create index if not exists idx_oo_doc_storage_path on onlyoffice_document(storage_id, full_path);

create table if not exists onlyoffice_document_version
(
    id                  integer primary key autoincrement,
    document_id         integer       not null,
    version             integer       not null,
    ds_key              varchar(255)  null,
    snapshot_path       varchar(1024) not null,
    changes_path        varchar(1024) null,
    server_version      varchar(64)   not null default '',
    saved_at            datetime      not null,
    last_editor_user_id integer       null,
    editors_json        text          null,
    size_bytes          bigint        not null default 0,
    source_version      integer       null,
    state               varchar(16)   not null
);
create unique index if not exists uk_oo_ver_doc_version on onlyoffice_document_version(document_id, version);
create index if not exists idx_oo_ver_doc_saved on onlyoffice_document_version(document_id, saved_at);
create index if not exists idx_oo_ver_saved on onlyoffice_document_version(saved_at);

create table if not exists onlyoffice_callback_operation
(
    id              integer primary key autoincrement,
    document_id     integer      not null,
    callback_key    varchar(255) not null,
    server_version  varchar(64)  not null default '',
    callback_status integer      not null,
    operation_type  varchar(16)  not null,
    state           varchar(16)  not null,
    error_message   text         null,
    created_at      datetime     not null,
    updated_at      datetime     not null
);
create unique index if not exists uk_oo_op_dedup on onlyoffice_callback_operation(document_id, callback_key, server_version, callback_status);
create index if not exists idx_oo_op_doc on onlyoffice_callback_operation(document_id);

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'onlyOfficeHistoryEnabled', 'OnlyOffice 文档历史总开关', 'false'
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'onlyOfficeHistoryEnabled');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'onlyOfficeHistoryDirName', 'OnlyOffice 历史目录名', '.zfile-history'
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'onlyOfficeHistoryDirName');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'onlyOfficeHistoryDirVisible', 'OnlyOffice 历史目录是否在文件列表可见', 'false'
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'onlyOfficeHistoryDirVisible');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'onlyOfficeHistoryRetentionVersions', 'OnlyOffice 历史每文档保留版本数', '20'
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'onlyOfficeHistoryRetentionVersions');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'onlyOfficeHistoryRetentionDays', 'OnlyOffice 历史保留天数（0 表示不限）', '90'
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'onlyOfficeHistoryRetentionDays');
