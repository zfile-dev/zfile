-- 向后兼容：为已有 upload 权限的记录追加 uploadOverwrite 权限

-- 补齐 user.default_permissions 中的 uploadOverwrite
UPDATE user
SET default_permissions = default_permissions || ',uploadOverwrite'
WHERE instr(',' || replace(coalesce(default_permissions, ''), ' ', '') || ',', ',upload,') > 0
  AND instr(',' || replace(coalesce(default_permissions, ''), ' ', '') || ',', ',uploadOverwrite,') = 0;

-- 补齐 user_storage_source.permissions 中的 uploadOverwrite
UPDATE user_storage_source
SET permissions = permissions || ',uploadOverwrite'
WHERE instr(',' || replace(coalesce(permissions, ''), ' ', '') || ',', ',upload,') > 0
  AND instr(',' || replace(coalesce(permissions, ''), ' ', '') || ',', ',uploadOverwrite,') = 0;

-- 补齐权限模板中的 uploadOverwrite
UPDATE permission_template
SET permissions = permissions || ',uploadOverwrite'
WHERE instr(',' || replace(coalesce(permissions, ''), ' ', '') || ',', ',upload,') > 0
  AND instr(',' || replace(coalesce(permissions, ''), ' ', '') || ',', ',uploadOverwrite,') = 0;
