INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'showFolderPasswordBadge', '是否显示密码文件夹锁图标', 'true'
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'showFolderPasswordBadge');
