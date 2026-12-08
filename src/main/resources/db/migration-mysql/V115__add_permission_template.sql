create table if not exists permission_template
(
    id          bigint auto_increment primary key,
    name        varchar(128) not null comment '模板名称',
    permissions text         null comment '权限集合, 逗号分隔',
    create_time datetime     null comment '创建时间',
    update_time datetime     null comment '更新时间'
) comment '权限快捷模板';

insert into permission_template (name, permissions, create_time, update_time)
values ('只读不可下载', 'preview', now(), now()),
       ('只读可下载', 'preview,download', now(), now()),
       ('上传下载', 'preview,download,upload,newFolder,rename', now(), now()),
       ('完全控制',
        'preview,download,upload,newFolder,newFile,textEdit,onlyOfficeEdit,batchDownload,packageDownload,copyDownloadLink,rename,copy,move,delete,search,generateLink,generateShortLink,customShortLinkKey,createShareLink,customShareKey',
        now(), now()),
       ('分享专用', 'preview,download,generateLink,createShareLink', now(), now());
