alter table user_storage_source
    add column proxy_upload_limit_speed int null comment '代理上传限速，单位 KB/s，null 表示继承存储源配置';
