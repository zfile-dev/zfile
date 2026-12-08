create table if not exists file_search_index
(
    id            integer primary key autoincrement,
    user_id       integer       not null,
    storage_id    integer       not null,
    root_path_hash char(32)     not null,
    path          varchar(2048) not null,
    file_name     varchar(255)  not null,
    file_name_lower varchar(255) not null,
    file_type     varchar(20)   not null,
    file_size     bigint        null,
    file_time     datetime      null,
    file_url      text          null,
    password_protected bit      null,
    update_time   datetime      not null
);

create index idx_file_search_scope on file_search_index (user_id, storage_id, root_path_hash);
create index idx_file_search_directory on file_search_index (user_id, storage_id, root_path_hash, path);
create index idx_file_search_name_lower on file_search_index (file_name_lower);
