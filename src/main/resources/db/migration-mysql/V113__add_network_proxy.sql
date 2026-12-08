create table if not exists network_proxy
(
    id          bigint auto_increment primary key,
    name        varchar(128) not null comment '代理名称',
    type        varchar(16)  not null comment '代理协议 HTTP/SOCKS',
    host        varchar(255) not null comment '代理主机 IP / 域名',
    port        int          not null comment '代理端口',
    username    varchar(255) null comment '代理认证用户名',
    password    varchar(255) null comment '代理认证密码',
    remark      varchar(512) null comment '备注',
    create_time datetime     null comment '创建时间',
    update_time datetime     null comment '更新时间'
) comment '网络出站代理池';
create index idx_network_proxy_name on network_proxy(name);
