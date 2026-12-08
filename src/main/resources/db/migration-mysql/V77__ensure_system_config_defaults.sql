-- 确保所有系统配置项存在（幂等操作，仅在配置项不存在时插入）
-- 此迁移用于全新安装时初始化默认配置

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'siteName', '站点名称', NULL FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'siteName');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'username', '管理员账号', NULL FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'username');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'password', '管理员密码', NULL FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'password');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'domain', '站点域名', NULL FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'domain');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'customCss', '自定义 CSS', NULL FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'customCss');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'customJs', '自定义 JS (可用于统计代码)', NULL FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'customJs');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'tableSize', '表格大小', 'small' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'tableSize');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'showDocument', '是否显示文档', 'true' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'showDocument');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'announcement', '网站公告', NULL FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'announcement');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'showAnnouncement', '是否显示网站公告', 'true' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'showAnnouncement');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'layout', '页面布局', 'full' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'layout');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'showLinkBtn', '是否显示生成直链按钮', 'true' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'showLinkBtn');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'showShortLink', '是否显示短链', 'true' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'showShortLink');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'showPathLink', '是否显示路径直链', 'true' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'showPathLink');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'installed', '是否已初始化安装', 'false' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'installed');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'avatar', '头像地址', NULL FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'avatar');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'icp', 'ICP 备案号', NULL FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'icp');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'customVideoSuffix', '自定义视频文件后缀格式', NULL FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'customVideoSuffix');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'customImageSuffix', '自定义图像文件后缀格式', NULL FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'customImageSuffix');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'customAudioSuffix', '自定义音频文件后缀格式', NULL FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'customAudioSuffix');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'customTextSuffix', '自定义文本文件后缀格式', NULL FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'customTextSuffix');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'directLinkPrefix', '直链前缀地址', 'directlink' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'directLinkPrefix');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'refererType', '直链 Referer 防盗链类型', 'off' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'refererType');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'refererAllowEmpty', '直链 Referer 是否允许为空', 'true' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'refererAllowEmpty');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'refererValue', '直链 Referer 值', NULL FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'refererValue');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'loginVerifyMode', '登陆验证方式，支持验证码和 2FA 认证', 'off' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'loginVerifyMode');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'loginVerifySecret', '登陆验证 Secret', NULL FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'loginVerifySecret');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'rootShowStorage', '根目录是否显示所有存储源', 'true' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'rootShowStorage');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'frontDomain', '前端域名，前后端分离情况下需要配置', NULL FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'frontDomain');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'recordLinkDownloadLog', '是否记录链接下载日志（直链、短链、代理下载）', 'true' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'recordLinkDownloadLog');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'recordFrontendDownloadLog', '是否记录前端下载日志（文件列表、分享页下载）', 'true' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'recordFrontendDownloadLog');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'recordPreviewLog', '是否记录预览日志', 'false' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'recordPreviewLog');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'showLogin', '是否在前台显示登陆按钮', 'true' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'showLogin');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'rsaHexKey', 'RSA 算法 HEX 格式密钥', NULL FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'rsaHexKey');
