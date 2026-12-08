alter table short_link
    add column user_id int null comment '创建用户 ID';

create index idx_short_link_user_id_create_date on short_link(user_id, create_date);
