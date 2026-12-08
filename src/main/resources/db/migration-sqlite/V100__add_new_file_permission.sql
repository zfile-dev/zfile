-- 向后兼容：为已有 upload 权限的记录追加 newFile 权限

-- 补齐 user.default_permissions 中的 newFile
UPDATE user
SET default_permissions = default_permissions || ',newFile'
WHERE instr(',' || replace(coalesce(default_permissions, ''), ' ', '') || ',', ',upload,') > 0
  AND instr(',' || replace(coalesce(default_permissions, ''), ' ', '') || ',', ',newFile,') = 0;

-- 补齐 user_storage_source.permissions 中的 newFile
UPDATE user_storage_source
SET permissions = permissions || ',newFile'
WHERE instr(',' || replace(coalesce(permissions, ''), ' ', '') || ',', ',upload,') > 0
  AND instr(',' || replace(coalesce(permissions, ''), ' ', '') || ',', ',newFile,') = 0;
