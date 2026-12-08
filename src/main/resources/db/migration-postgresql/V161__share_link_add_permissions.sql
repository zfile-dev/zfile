-- 分享权限：预览、下载、批量下载、打包下载
ALTER TABLE share_link
    ADD COLUMN allow_preview boolean NOT NULL DEFAULT false,
    ADD COLUMN allow_download boolean NOT NULL DEFAULT false,
    ADD COLUMN allow_batch_download boolean NOT NULL DEFAULT false,
    ADD COLUMN allow_package_download boolean NOT NULL DEFAULT false;

comment on column "share_link"."allow_preview" is '分享是否允许预览文件内容';
comment on column "share_link"."allow_download" is '分享是否显示下载入口';
comment on column "share_link"."allow_batch_download" is '分享是否显示批量下载入口';
comment on column "share_link"."allow_package_download" is '分享是否显示打包下载入口';

-- 已有分享按迁移时创建者在该存储源的权限取值；批量下载与打包下载依赖下载权限。
-- 创建者或存储源已不存在、或无权限记录时保持默认值 false。
UPDATE share_link
SET allow_preview = EXISTS (
    SELECT 1
    FROM user_storage_source uss
    JOIN storage_source ss ON ss.id = uss.storage_source_id
    WHERE uss.user_id = share_link.user_id
      AND ss.key = share_link.storage_key
      AND (',' || replace(coalesce(uss.permissions, ''), ' ', '') || ',') LIKE '%,preview,%'
),
    allow_download = EXISTS (
    SELECT 1
    FROM user_storage_source uss
    JOIN storage_source ss ON ss.id = uss.storage_source_id
    WHERE uss.user_id = share_link.user_id
      AND ss.key = share_link.storage_key
      AND (',' || replace(coalesce(uss.permissions, ''), ' ', '') || ',') LIKE '%,download,%'
),
    allow_batch_download = EXISTS (
    SELECT 1
    FROM user_storage_source uss
    JOIN storage_source ss ON ss.id = uss.storage_source_id
    WHERE uss.user_id = share_link.user_id
      AND ss.key = share_link.storage_key
      AND (',' || replace(coalesce(uss.permissions, ''), ' ', '') || ',') LIKE '%,download,%'
      AND (',' || replace(coalesce(uss.permissions, ''), ' ', '') || ',') LIKE '%,batchDownload,%'
),
    allow_package_download = EXISTS (
    SELECT 1
    FROM user_storage_source uss
    JOIN storage_source ss ON ss.id = uss.storage_source_id
    WHERE uss.user_id = share_link.user_id
      AND ss.key = share_link.storage_key
      AND (',' || replace(coalesce(uss.permissions, ''), ' ', '') || ',') LIKE '%,download,%'
      AND (',' || replace(coalesce(uss.permissions, ''), ' ', '') || ',') LIKE '%,packageDownload,%'
);
