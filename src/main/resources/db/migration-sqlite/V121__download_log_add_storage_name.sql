-- download_log 增加存储源名称快照列，写入时落库，删除存储源后仍保留历史名称
alter table download_log add column storage_name varchar(255);

-- 回填：按当前仍存在的存储源名称补齐历史行；已删除存储源的行匹配不到，留 null 由展示层兜底
update download_log
set storage_name = (
    select s.name from storage_source s where s.`key` = download_log.storage_key
)
where storage_name is null;
