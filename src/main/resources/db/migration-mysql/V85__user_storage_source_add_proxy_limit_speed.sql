alter table user_storage_source
    add column proxy_limit_speed int null comment '代理下载限速，单位 KB/s，null 表示继承存储源配置';

create index idx_user_storage_source_user_storage on user_storage_source(user_id, storage_source_id);
