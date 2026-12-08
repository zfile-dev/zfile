INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'tusMaxUploadSize', 'tus 单文件最大上传大小（字节）', '10737418240'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'tusMaxUploadSize');
