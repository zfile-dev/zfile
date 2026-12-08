create table if not exists sa_token_data
(
    key_name    varchar(255) primary key, -- Sa-Token 数据 key
    value_text  text         null,        -- 序列化后的数据
    value_type  varchar(16)  not null,    -- 数据类型：STRING/OBJECT
    expire_time integer      not null,    -- 过期时间戳，单位毫秒；-1 表示永不过期
    create_time datetime     not null,    -- 创建时间
    update_time datetime     not null     -- 更新时间
);

create index idx_sa_token_data_expire_time on sa_token_data(expire_time);
