CREATE TABLE IF NOT EXISTS ldap_config
(
    id                              integer primary key,
    enabled                         bit          not null default 0,
    login_tab_name                  varchar(64)  not null default 'LDAP 登录',
    protocol                        varchar(16)  not null default 'LDAP',
    server_address                  varchar(255) null,
    bind_username                   varchar(512) null,
    bind_password                   varchar(1024) null,
    skip_certificate_verification   bit          not null default 0,
    base_dn                         varchar(512) null,
    user_search_base_dn             varchar(512) null,
    user_search_filter              varchar(1024) null,
    stable_id_attribute             varchar(255) null,
    username_attribute              varchar(255) null,
    nickname_attribute              varchar(255) null,
    email_attribute                 varchar(255) null,
    create_time                     datetime     null,
    update_time                     datetime     null
);

INSERT INTO ldap_config (id, enabled, login_tab_name, protocol, skip_certificate_verification, create_time)
VALUES (1, 0, 'LDAP 登录', 'LDAP', 0, datetime(CURRENT_TIMESTAMP, 'localtime'));

CREATE TABLE IF NOT EXISTS ldap_user_binding
(
    id          integer primary key autoincrement,
    config_id   integer      not null,
    user_id     integer      not null,
    stable_id   varchar(512) not null,
    create_time datetime     not null,
    update_time datetime     not null
);

CREATE UNIQUE INDEX uk_ldap_user_binding_config_stable_id
    ON ldap_user_binding(config_id, stable_id);
CREATE UNIQUE INDEX uk_ldap_user_binding_user_id
    ON ldap_user_binding(user_id);

INSERT INTO user (id, username, nickname, email_verified, password, enable, create_time, default_permissions)
VALUES (-1, 'ldap-template', 'LDAP 虚拟新用户', 0, NULL, 1, datetime(CURRENT_TIMESTAMP, 'localtime'), '');
