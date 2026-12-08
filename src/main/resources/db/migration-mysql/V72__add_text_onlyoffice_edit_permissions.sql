-- 向后兼容：为已有 upload 权限的记录追加 textEdit 和 onlyOfficeEdit 权限

-- 补齐 user.default_permissions 中的 textEdit
UPDATE user
SET default_permissions = CONCAT_WS(',', NULLIF(default_permissions, ''), 'textEdit')
WHERE CONCAT(',', REPLACE(IFNULL(default_permissions, ''), ' ', ''), ',') LIKE '%,upload,%'
  AND CONCAT(',', REPLACE(IFNULL(default_permissions, ''), ' ', ''), ',') NOT LIKE '%,textEdit,%';

-- 补齐 user.default_permissions 中的 onlyOfficeEdit
UPDATE user
SET default_permissions = CONCAT_WS(',', NULLIF(default_permissions, ''), 'onlyOfficeEdit')
WHERE CONCAT(',', REPLACE(IFNULL(default_permissions, ''), ' ', ''), ',') LIKE '%,upload,%'
  AND CONCAT(',', REPLACE(IFNULL(default_permissions, ''), ' ', ''), ',') NOT LIKE '%,onlyOfficeEdit,%';

-- 补齐 user_storage_source.permissions 中的 textEdit
UPDATE user_storage_source
SET permissions = CONCAT_WS(',', NULLIF(permissions, ''), 'textEdit')
WHERE CONCAT(',', REPLACE(IFNULL(permissions, ''), ' ', ''), ',') LIKE '%,upload,%'
  AND CONCAT(',', REPLACE(IFNULL(permissions, ''), ' ', ''), ',') NOT LIKE '%,textEdit,%';

-- 补齐 user_storage_source.permissions 中的 onlyOfficeEdit
UPDATE user_storage_source
SET permissions = CONCAT_WS(',', NULLIF(permissions, ''), 'onlyOfficeEdit')
WHERE CONCAT(',', REPLACE(IFNULL(permissions, ''), ' ', ''), ',') LIKE '%,upload,%'
  AND CONCAT(',', REPLACE(IFNULL(permissions, ''), ' ', ''), ',') NOT LIKE '%,onlyOfficeEdit,%';
