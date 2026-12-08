-- 分享权限：预览、下载、批量下载、打包下载
ALTER TABLE share_link
    ADD COLUMN allow_preview tinyint(1) NOT NULL DEFAULT 0 COMMENT '分享是否允许预览文件内容',
    ADD COLUMN allow_download tinyint(1) NOT NULL DEFAULT 0 COMMENT '分享是否显示下载入口',
    ADD COLUMN allow_batch_download tinyint(1) NOT NULL DEFAULT 0 COMMENT '分享是否显示批量下载入口',
    ADD COLUMN allow_package_download tinyint(1) NOT NULL DEFAULT 0 COMMENT '分享是否显示打包下载入口';

-- 已有分享按迁移时创建者在该存储源的权限取值；批量下载与打包下载依赖下载权限。
-- 创建者或存储源已不存在、或无权限记录时保持默认值 false。
-- 存储源 key 按字节比较：storage_source 沿用库默认排序规则，share_link 建表时指定了 utf8mb4，
-- 两者排序规则可能不同，直接用 = 比较会报 Illegal mix of collations。
UPDATE share_link
SET allow_preview = EXISTS (
    SELECT 1
    FROM user_storage_source uss
    JOIN storage_source ss ON ss.id = uss.storage_source_id
    WHERE uss.user_id = share_link.user_id
      AND CAST(ss.`key` AS BINARY) = CAST(share_link.storage_key AS BINARY)
      AND CONCAT(',', REPLACE(IFNULL(uss.`permissions`, ''), ' ', ''), ',') LIKE '%,preview,%'
),
    allow_download = EXISTS (
    SELECT 1
    FROM user_storage_source uss
    JOIN storage_source ss ON ss.id = uss.storage_source_id
    WHERE uss.user_id = share_link.user_id
      AND CAST(ss.`key` AS BINARY) = CAST(share_link.storage_key AS BINARY)
      AND CONCAT(',', REPLACE(IFNULL(uss.`permissions`, ''), ' ', ''), ',') LIKE '%,download,%'
),
    allow_batch_download = EXISTS (
    SELECT 1
    FROM user_storage_source uss
    JOIN storage_source ss ON ss.id = uss.storage_source_id
    WHERE uss.user_id = share_link.user_id
      AND CAST(ss.`key` AS BINARY) = CAST(share_link.storage_key AS BINARY)
      AND CONCAT(',', REPLACE(IFNULL(uss.`permissions`, ''), ' ', ''), ',') LIKE '%,download,%'
      AND CONCAT(',', REPLACE(IFNULL(uss.`permissions`, ''), ' ', ''), ',') LIKE '%,batchDownload,%'
),
    allow_package_download = EXISTS (
    SELECT 1
    FROM user_storage_source uss
    JOIN storage_source ss ON ss.id = uss.storage_source_id
    WHERE uss.user_id = share_link.user_id
      AND CAST(ss.`key` AS BINARY) = CAST(share_link.storage_key AS BINARY)
      AND CONCAT(',', REPLACE(IFNULL(uss.`permissions`, ''), ' ', ''), ',') LIKE '%,download,%'
      AND CONCAT(',', REPLACE(IFNULL(uss.`permissions`, ''), ' ', ''), ',') LIKE '%,packageDownload,%'
);
