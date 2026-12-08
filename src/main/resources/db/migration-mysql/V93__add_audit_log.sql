create table if not exists audit_log
(
    id int auto_increment primary key,
    `type` varchar(64) not null comment '审计类型',
    `action` varchar(64) not null comment '审计动作',
    `result` varchar(32) not null comment '审计结果',
    actor_id int null comment '操作者 ID',
    actor_name varchar(128) null comment '操作者名称',
    resource_type varchar(64) null comment '资源类型',
    resource_id varchar(128) null comment '资源 ID',
    resource_name varchar(255) null comment '资源名称',
    ip varchar(255) null comment '访问 IP',
    user_agent varchar(512) null comment 'User-Agent',
    trace_id varchar(64) null comment 'Trace ID',
    summary varchar(512) null comment '摘要',
    detail text null comment '详情',
    create_time datetime not null comment '创建时间'
) comment '审计日志';

create index idx_audit_log_create_time on audit_log(create_time);
create index idx_audit_log_type_action_time on audit_log(`type`, `action`, create_time);
create index idx_audit_log_actor_time on audit_log(actor_id, create_time);
create index idx_audit_log_ip_time on audit_log(ip, create_time);

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'auditLogEnabled', '是否启用审计日志', 'true' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'auditLogEnabled');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'auditLogRetentionDays', '审计日志保留天数', '90' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'auditLogRetentionDays');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'auditLogDisabledTypes', '禁用的审计日志类型', '[]' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'auditLogDisabledTypes');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'auditLogDisabledActions', '禁用的审计日志动作', '[]' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'auditLogDisabledActions');