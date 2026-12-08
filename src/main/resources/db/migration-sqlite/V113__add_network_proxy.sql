create table if not exists network_proxy
(
    id          integer primary key autoincrement,
    name        varchar(128) not null,
    type        varchar(16)  not null,
    host        varchar(255) not null,
    port        integer      not null,
    username    varchar(255) null,
    password    varchar(255) null,
    remark      varchar(512) null,
    create_time datetime     null,
    update_time datetime     null
);
create index if not exists idx_network_proxy_name on network_proxy(name);
