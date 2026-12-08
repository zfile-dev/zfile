alter table user_storage_source
    add column proxy_limit_speed integer;

create index if not exists idx_user_storage_source_user_storage on user_storage_source(user_id, storage_source_id);
