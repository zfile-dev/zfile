-- 向后兼容：为已有 upload 权限的记录追加 uploadOverwrite 权限

-- 补齐 user.default_permissions 中的 uploadOverwrite
UPDATE "user"
SET default_permissions = default_permissions || ',uploadOverwrite'
WHERE (',' || replace(coalesce(default_permissions, ''), ' ', '') || ',') LIKE '%,upload,%'
  AND (',' || replace(coalesce(default_permissions, ''), ' ', '') || ',') NOT LIKE '%,uploadOverwrite,%';

-- 补齐 user_storage_source.permissions 中的 uploadOverwrite
UPDATE user_storage_source
SET permissions = permissions || ',uploadOverwrite'
WHERE (',' || replace(coalesce(permissions, ''), ' ', '') || ',') LIKE '%,upload,%'
  AND (',' || replace(coalesce(permissions, ''), ' ', '') || ',') NOT LIKE '%,uploadOverwrite,%';

-- 补齐权限模板中的 uploadOverwrite
UPDATE permission_template
SET permissions = permissions || ',uploadOverwrite'
WHERE (',' || replace(coalesce(permissions, ''), ' ', '') || ',') LIKE '%,upload,%'
  AND (',' || replace(coalesce(permissions, ''), ' ', '') || ',') NOT LIKE '%,uploadOverwrite,%';
