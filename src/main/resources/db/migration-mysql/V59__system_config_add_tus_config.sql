INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'tusStoragePath', 'tus 上传缓存存储路径', ''
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'tusStoragePath');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'tusUploadExpiration', 'tus 上传会话过期时间（毫秒）', '86400000'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'tusUploadExpiration');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'tusChunkSize', 'tus 上传分片大小（字节）', '41943040'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'tusChunkSize');