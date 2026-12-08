-- 登录页是否显示备案号开关，默认启用
INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'loginShowIcp', '登录页是否显示备案号', 'true' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'loginShowIcp');
