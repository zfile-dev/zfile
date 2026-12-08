alter table readme_config
    add column match_mode varchar(32) null comment '目录文档规则匹配模式';

alter table readme_config
    add column match_target varchar(255) null comment '目录文档规则匹配目标';

alter table filter_config
    add column match_mode varchar(32) null comment '文件过滤规则匹配模式';

alter table filter_config
    add column match_target varchar(255) null comment '文件过滤规则匹配目标';
