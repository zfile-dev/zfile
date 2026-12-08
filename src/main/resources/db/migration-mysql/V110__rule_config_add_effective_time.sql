alter table password_config
    add column effective_start_time datetime null comment '密码规则生效起始时间, 为空表示无起始限制';

alter table password_config
    add column effective_end_time datetime null comment '密码规则生效结束时间, 为空表示永不过期';

alter table readme_config
    add column effective_start_time datetime null comment '目录文档规则生效起始时间, 为空表示无起始限制';

alter table readme_config
    add column effective_end_time datetime null comment '目录文档规则生效结束时间, 为空表示永不过期';

alter table filter_config
    add column effective_start_time datetime null comment '文件过滤规则生效起始时间, 为空表示无起始限制';

alter table filter_config
    add column effective_end_time datetime null comment '文件过滤规则生效结束时间, 为空表示永不过期';
