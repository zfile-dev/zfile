-- 向后兼容：为已有 upload 权限的记录追加 textEdit 和 onlyOfficeEdit 权限

-- 补齐 user.default_permissions 中的 textEdit
UPDATE user
SET default_permissions = default_permissions || ',textEdit'
WHERE instr(',' || replace(coalesce(default_permissions, ''), ' ', '') || ',', ',upload,') > 0
  AND instr(',' || replace(coalesce(default_permissions, ''), ' ', '') || ',', ',textEdit,') = 0;

-- 补齐 user.default_permissions 中的 onlyOfficeEdit
UPDATE user
SET default_permissions = default_permissions || ',onlyOfficeEdit'
WHERE instr(',' || replace(coalesce(default_permissions, ''), ' ', '') || ',', ',upload,') > 0
  AND instr(',' || replace(coalesce(default_permissions, ''), ' ', '') || ',', ',onlyOfficeEdit,') = 0;

-- 补齐 user_storage_source.permissions 中的 textEdit
UPDATE user_storage_source
SET permissions = permissions || ',textEdit'
WHERE instr(',' || replace(coalesce(permissions, ''), ' ', '') || ',', ',upload,') > 0
  AND instr(',' || replace(coalesce(permissions, ''), ' ', '') || ',', ',textEdit,') = 0;

-- 补齐 user_storage_source.permissions 中的 onlyOfficeEdit
UPDATE user_storage_source
SET permissions = permissions || ',onlyOfficeEdit'
WHERE instr(',' || replace(coalesce(permissions, ''), ' ', '') || ',', ',upload,') > 0
  AND instr(',' || replace(coalesce(permissions, ''), ' ', '') || ',', ',onlyOfficeEdit,') = 0;
