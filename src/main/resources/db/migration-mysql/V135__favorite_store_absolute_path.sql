-- 收藏路径从用户根目录相对口径迁移为存储源根目录绝对口径，避免用户 root_path 变化后指向漂移。
alter table file_favorite
    modify column file_path text character set utf8mb4 collate utf8mb4_bin not null
        comment '相对存储源根目录的绝对路径';

update file_favorite ff
left join user_storage_source uss
    on uss.user_id = ff.user_id and uss.storage_source_id = ff.storage_id
set ff.file_path = case
    when coalesce(nullif(trim(uss.root_path), ''), '/') = '/'
        then concat('/', trim(leading '/' from ff.file_path))
    when ff.file_path = '/'
        then trim(trailing '/' from uss.root_path)
    else concat(trim(trailing '/' from uss.root_path), '/', trim(leading '/' from ff.file_path))
end;

-- 路径规范化后可能合并历史上仅缺少开头斜杠的重复项，保留最早一条。
-- MySQL 5.7 不支持窗口函数，且删除目标表不能直接出现在同级子查询中，因此增加派生表层强制物化。
delete from file_favorite
where id not in (select keep_id
                 from (select min(id) as keep_id
                       from file_favorite
                       group by user_id, storage_id, file_path) retained_favorite);

alter table file_favorite
    drop index idx_file_favorite_user_storage_path;

update file_favorite
set path_hash = md5(file_path);

alter table file_favorite
    modify column path_hash char(32) not null comment '存储源根口径绝对路径 MD5';

create unique index idx_file_favorite_user_storage_path
    on file_favorite (user_id, storage_id, path_hash);
