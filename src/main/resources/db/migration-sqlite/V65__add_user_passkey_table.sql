create table if not exists user_passkey
(
    id            integer primary key autoincrement,
    user_id       integer      not null, -- 用户ID
    credential_id varchar(255) not null, -- 凭证ID
    public_key_cose blob       not null, -- 公钥(COSE)
    sign_count    integer      not null default 0, -- 签名计数
    aaguid        varchar(36)  null, -- 设备标识(AAGUID)
    device_name   varchar(255) null, -- 设备名称
    transports    varchar(255) null, -- 传输方式
    created_at    datetime     not null, -- 创建时间
    last_used_at  datetime     null -- 最后使用时间
);

create unique index idx_user_passkey_credential_id on user_passkey(credential_id);
create index idx_user_passkey_user_id on user_passkey(user_id);

