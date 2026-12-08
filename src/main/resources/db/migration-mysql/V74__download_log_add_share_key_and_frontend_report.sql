-- 新增字段支持前端上报下载日志
ALTER TABLE download_log ADD COLUMN share_key VARCHAR(64) AFTER short_key;
ALTER TABLE download_log ADD COLUMN file_count INT DEFAULT 1 AFTER share_key;
ALTER TABLE download_log ADD COLUMN file_list TEXT AFTER file_count;

-- 新增索引
CREATE INDEX idx_download_log_share_key ON download_log(share_key);
CREATE INDEX idx_download_log_download_type ON download_log(download_type);

-- 重命名配置项
UPDATE system_config
SET name  = 'recordLinkDownloadLog',
    title = '是否记录链接下载日志（直链、短链、代理下载）'
WHERE name = 'recordDownloadLog';

-- 确保配置项存在
INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'recordLinkDownloadLog', '是否记录链接下载日志（直链、短链、代理下载）', 'true' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'recordLinkDownloadLog');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'recordFrontendDownloadLog', '是否记录前端下载日志（文件列表、分享页下载）', 'true' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'recordFrontendDownloadLog');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'recordPreviewLog', '是否记录预览日志', 'false' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'recordPreviewLog');
