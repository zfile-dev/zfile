create table if not exists user_preference
(
    id               integer primary key autoincrement,
    user_id          integer      not null, -- 用户 ID
    preference_key   varchar(128) not null, -- 偏好键
    preference_value text         not null, -- 偏好值 JSON
    create_time      datetime     not null, -- 创建时间
    update_time      datetime     not null -- 更新时间
);

create unique index idx_user_preference_user_key on user_preference(user_id, preference_key);
create index idx_user_preference_user_id on user_preference(user_id);
