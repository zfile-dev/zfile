alter table password_config
    add column match_mode varchar(32) null comment '密码规则匹配模式';

alter table password_config
    add column match_target varchar(255) null comment '密码规则匹配目标';
