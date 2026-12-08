create table if not exists audit_log
(
    id integer primary key autoincrement,
    `type` varchar(64) not null,
    `action` varchar(64) not null,
    `result` varchar(32) not null,
    actor_id integer null,
    actor_name varchar(128) null,
    resource_type varchar(64) null,
    resource_id varchar(128) null,
    resource_name varchar(255) null,
    ip varchar(255) null,
    user_agent varchar(512) null,
    trace_id varchar(64) null,
    summary varchar(512) null,
    detail text null,
    create_time datetime not null
);

create index if not exists idx_audit_log_create_time on audit_log(create_time);
create index if not exists idx_audit_log_type_action_time on audit_log(`type`, `action`, create_time);
create index if not exists idx_audit_log_actor_time on audit_log(actor_id, create_time);
create index if not exists idx_audit_log_ip_time on audit_log(ip, create_time);

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'auditLogEnabled', '是否启用审计日志', 'true'
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'auditLogEnabled');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'auditLogRetentionDays', '审计日志保留天数', '90'
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'auditLogRetentionDays');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'auditLogDisabledTypes', '禁用的审计日志类型', '[]'
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'auditLogDisabledTypes');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'auditLogDisabledActions', '禁用的审计日志动作', '[]'
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'auditLogDisabledActions');