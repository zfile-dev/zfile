-- 拆分链接下载日志开关为：直链 / 短链 / 代理下载 三个独立开关
-- 旧 recordLinkDownloadLog 重命名为直链开关（值天然继承），短链、代理复制直链值，保证升级前后行为不变

-- 1. 直链：重命名旧开关，继承原值
UPDATE system_config
SET name  = 'recordDirectLinkDownloadLog',
    title = '是否记录直链下载日志'
WHERE name = 'recordLinkDownloadLog';

-- 2. 直链兜底：旧开关不存在时确保直链开关存在
INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'recordDirectLinkDownloadLog', '是否记录直链下载日志', 'true' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'recordDirectLinkDownloadLog');

-- 3. 短链：复制直链开关的值（派生表包一层，规避 MySQL 同表子查询限制）
INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'recordShortLinkDownloadLog', '是否记录短链下载日志',
       COALESCE((SELECT value FROM (SELECT value FROM system_config WHERE name = 'recordDirectLinkDownloadLog') AS t), 'true') FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'recordShortLinkDownloadLog');

-- 4. 代理下载：复制直链开关的值
INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'recordProxyDownloadLog', '是否记录代理下载日志',
       COALESCE((SELECT value FROM (SELECT value FROM system_config WHERE name = 'recordDirectLinkDownloadLog') AS t), 'true') FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'recordProxyDownloadLog');