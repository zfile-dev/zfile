create table if not exists permission_template
(
    id          integer primary key autoincrement,
    name        varchar(128) not null,
    permissions text     null,
    create_time datetime null,
    update_time datetime null
);

insert into permission_template (name, permissions, create_time, update_time)
values ('只读不可下载', 'preview', datetime('now'), datetime('now')),
       ('只读可下载', 'preview,download', datetime('now'), datetime('now')),
       ('上传下载', 'preview,download,upload,newFolder,rename', datetime('now'), datetime('now')),
       ('完全控制',
        'preview,download,upload,newFolder,newFile,textEdit,onlyOfficeEdit,batchDownload,packageDownload,copyDownloadLink,rename,copy,move,delete,search,generateLink,generateShortLink,customShortLinkKey,createShareLink,customShareKey',
        datetime('now'), datetime('now')),
       ('分享专用', 'preview,download,generateLink,createShareLink', datetime('now'), datetime('now'));
