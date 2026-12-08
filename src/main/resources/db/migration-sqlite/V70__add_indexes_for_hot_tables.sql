-- download_log：统计/排行/清理大量依赖 create_time、storage_key、short_key
create index if not exists idx_download_log_create_time on download_log(create_time);
create index if not exists idx_download_log_storage_time on download_log(storage_key, create_time);
create index if not exists idx_download_log_short_key on download_log(short_key);

-- short_link：通过 short_key 查询、按 expire_date 清理
create index if not exists idx_short_link_short_key on short_link(short_key);
create index if not exists idx_short_link_expire_date on short_link(expire_date);

-- storage_source：通过 key 查询（高频）
create index if not exists idx_storage_source_key on storage_source(`key`);
