-- 向后兼容：为已有 upload 权限的记录追加 newFile 权限

-- 补齐 user.default_permissions 中的 newFile
UPDATE user
SET default_permissions = CONCAT_WS(',', NULLIF(default_permissions, ''), 'newFile')
WHERE CONCAT(',', REPLACE(IFNULL(default_permissions, ''), ' ', ''), ',') LIKE '%,upload,%'
  AND CONCAT(',', REPLACE(IFNULL(default_permissions, ''), ' ', ''), ',') NOT LIKE '%,newFile,%';

-- 补齐 user_storage_source.permissions 中的 newFile
UPDATE user_storage_source
SET permissions = CONCAT_WS(',', NULLIF(permissions, ''), 'newFile')
WHERE CONCAT(',', REPLACE(IFNULL(permissions, ''), ' ', ''), ',') LIKE '%,upload,%'
  AND CONCAT(',', REPLACE(IFNULL(permissions, ''), ' ', ''), ',') NOT LIKE '%,newFile,%';
