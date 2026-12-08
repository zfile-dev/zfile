INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'folderClickMode', '默认文件夹点击模式',
       COALESCE((SELECT value FROM system_config WHERE name = 'fileClickMode' ORDER BY id DESC LIMIT 1), 'dbclick')
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'folderClickMode');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'mobileFolderClickMode', '移动端默认文件夹点击模式',
       COALESCE((SELECT value FROM system_config WHERE name = 'mobileFileClickMode' ORDER BY id DESC LIMIT 1),
                (SELECT value FROM system_config WHERE name = 'fileClickMode' ORDER BY id DESC LIMIT 1),
                'dbclick')
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'mobileFolderClickMode');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'actionMode', 'PC 端操作菜单模式', 'context'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'actionMode');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'mobileActionMode', '移动端操作菜单模式', 'both'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'mobileActionMode');
