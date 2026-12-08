-- 收藏路径从用户根目录相对口径迁移为存储源根目录绝对口径，避免用户 root_path 变化后指向漂移。
alter table file_favorite alter column file_path type text;

with favorite_root as (select ff.id, uss.root_path
                       from file_favorite ff
                       left join user_storage_source uss
                           on uss.user_id = ff.user_id and uss.storage_source_id = ff.storage_id)
update file_favorite ff
set file_path = case
    when coalesce(nullif(trim(favorite_root.root_path), ''), '/') = '/'
        then '/' || ltrim(ff.file_path, '/')
    when ff.file_path = '/'
        then rtrim(favorite_root.root_path, '/')
    else rtrim(favorite_root.root_path, '/') || '/' || ltrim(ff.file_path, '/')
end
from favorite_root
where favorite_root.id = ff.id;

-- 路径规范化后可能合并历史上仅缺少开头斜杠的重复项，保留最早一条。
delete from file_favorite
where id not in (select min(id)
                 from file_favorite
                 group by user_id, storage_id, file_path);

drop index idx_file_favorite_user_storage_path;
update file_favorite
set path_hash = md5(file_path);
create unique index idx_file_favorite_user_storage_path
    on file_favorite (user_id, storage_id, path_hash);
comment on column file_favorite.file_path is '相对存储源根目录的绝对路径';
comment on column file_favorite.path_hash is '存储源根口径绝对路径 MD5';
