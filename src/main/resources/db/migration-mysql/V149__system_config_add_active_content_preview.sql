-- 新增系统配置：是否允许在线预览可执行内容（HTML/SVG 等），默认关闭。
-- 关闭时代理下载对 HTML/XHTML 强制 attachment + application/octet-stream，SVG 附加 CSP 禁用脚本，防止用户上传的可执行内容在本站域名下被浏览器渲染（XSS）。

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'allowActiveContentPreview', '是否允许在线预览可执行内容（HTML/SVG 等）', 'false' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'allowActiveContentPreview');