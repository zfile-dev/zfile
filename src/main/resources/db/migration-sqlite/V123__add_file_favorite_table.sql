create table if not exists file_favorite
(
    id          integer primary key autoincrement,
    user_id     integer       not null, -- 用户 ID
    storage_id  integer       not null, -- 存储源 ID(稳定主键)
    file_path   varchar(1024) not null, -- 文件完整路径 fullPath
    path_hash   char(32)      not null, -- md5(file_path), 唯一约束用
    file_name   varchar(255)  not null, -- 冗余文件名(展示/排序)
    file_type   varchar(20)   not null, -- FILE / FOLDER
    create_time datetime      not null  -- 收藏时间
);

create unique index idx_file_favorite_user_storage_path on file_favorite (user_id, storage_id, path_hash);
create index idx_file_favorite_user on file_favorite (user_id);
