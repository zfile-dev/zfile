-- @pro-start
INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'loginCopyright', '登录页版权信息', '© {{year}} ZFile. All rights reserved.' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'loginCopyright');
INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'homeCopyright', '首页版权信息', 'Powered by [ZFile](https://github.com/zfile-dev/zfile)' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'homeCopyright');
-- @pro-end
