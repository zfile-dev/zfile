create table if not exists user_2fa
(
    id         integer primary key autoincrement,
    user_id    integer      not null, -- 用户ID
    secret     varchar(255) not null, -- 2FA 密钥
    enabled    bit          not null default 0, -- 是否启用
    created_at datetime     not null, -- 创建时间
    updated_at datetime     null -- 更新时间
);

create unique index idx_user_2fa_user_id on user_2fa(user_id);
