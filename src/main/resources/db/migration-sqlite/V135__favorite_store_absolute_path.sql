-- 收藏路径从用户根目录相对口径迁移为存储源根目录绝对口径，避免用户 root_path 变化后指向漂移。
update file_favorite as ff
set file_path = case
    when coalesce(nullif(trim((select uss.root_path
                               from user_storage_source uss
                               where uss.user_id = ff.user_id
                                 and uss.storage_source_id = ff.storage_id
                               limit 1)), ''), '/') = '/'
        then '/' || ltrim(ff.file_path, '/')
    when ff.file_path = '/'
        then rtrim((select uss.root_path
                    from user_storage_source uss
                    where uss.user_id = ff.user_id
                      and uss.storage_source_id = ff.storage_id
                    limit 1), '/')
    else rtrim((select uss.root_path
                from user_storage_source uss
                where uss.user_id = ff.user_id
                  and uss.storage_source_id = ff.storage_id
                limit 1), '/') || '/' || ltrim(ff.file_path, '/')
end;

-- 路径规范化后可能合并历史上仅缺少开头斜杠的重复项，保留最早一条。
delete from file_favorite
where id not in (select min(id)
                 from file_favorite
                 group by user_id, storage_id, file_path);

-- SQLite 无内置 md5，保留 path_hash 供应用写入，并以完整绝对路径建立唯一索引。
drop index if exists idx_file_favorite_user_storage_path;
create unique index idx_file_favorite_user_storage_path
    on file_favorite (user_id, storage_id, file_path);
