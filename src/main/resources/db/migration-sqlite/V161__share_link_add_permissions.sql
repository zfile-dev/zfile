-- 分享权限：预览、下载、批量下载、打包下载
ALTER TABLE share_link ADD COLUMN allow_preview integer not null default 0;
ALTER TABLE share_link ADD COLUMN allow_download integer not null default 0;
ALTER TABLE share_link ADD COLUMN allow_batch_download integer not null default 0;
ALTER TABLE share_link ADD COLUMN allow_package_download integer not null default 0;

-- 已有分享按迁移时创建者在该存储源的权限取值；批量下载与打包下载依赖下载权限。
-- 创建者或存储源已不存在、或无权限记录时保持默认值 false。
UPDATE share_link
SET allow_preview = EXISTS (
    SELECT 1
    FROM user_storage_source uss
    JOIN storage_source ss ON ss.id = uss.storage_source_id
    WHERE uss.user_id = share_link.user_id
      AND ss.key = share_link.storage_key
      AND instr(',' || replace(coalesce(uss.permissions, ''), ' ', '') || ',', ',preview,') > 0
),
    allow_download = EXISTS (
    SELECT 1
    FROM user_storage_source uss
    JOIN storage_source ss ON ss.id = uss.storage_source_id
    WHERE uss.user_id = share_link.user_id
      AND ss.key = share_link.storage_key
      AND instr(',' || replace(coalesce(uss.permissions, ''), ' ', '') || ',', ',download,') > 0
),
    allow_batch_download = EXISTS (
    SELECT 1
    FROM user_storage_source uss
    JOIN storage_source ss ON ss.id = uss.storage_source_id
    WHERE uss.user_id = share_link.user_id
      AND ss.key = share_link.storage_key
      AND instr(',' || replace(coalesce(uss.permissions, ''), ' ', '') || ',', ',download,') > 0
      AND instr(',' || replace(coalesce(uss.permissions, ''), ' ', '') || ',', ',batchDownload,') > 0
),
    allow_package_download = EXISTS (
    SELECT 1
    FROM user_storage_source uss
    JOIN storage_source ss ON ss.id = uss.storage_source_id
    WHERE uss.user_id = share_link.user_id
      AND ss.key = share_link.storage_key
      AND instr(',' || replace(coalesce(uss.permissions, ''), ' ', '') || ',', ',download,') > 0
      AND instr(',' || replace(coalesce(uss.permissions, ''), ' ', '') || ',', ',packageDownload,') > 0
);
