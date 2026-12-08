-- 为管理员默认补齐自定义短链权限（customShortLinkKey）

-- 补齐 user.default_permissions 中的 customShortLinkKey
UPDATE user
SET default_permissions = CASE
    WHEN default_permissions IS NULL OR trim(coalesce(default_permissions, '')) = '' THEN 'customShortLinkKey'
    WHEN instr(',' || replace(coalesce(default_permissions, ''), ' ', '') || ',', ',customShortLinkKey,') = 0 THEN default_permissions || ',customShortLinkKey'
    ELSE default_permissions
END
WHERE id = 1
  AND (
        default_permissions IS NULL
        OR trim(coalesce(default_permissions, '')) = ''
        OR instr(',' || replace(coalesce(default_permissions, ''), ' ', '') || ',', ',customShortLinkKey,') = 0
    );

-- 补齐 user_storage_source.permissions 中的 customShortLinkKey
UPDATE user_storage_source
SET permissions = CASE
    WHEN permissions IS NULL OR trim(coalesce(permissions, '')) = '' THEN 'customShortLinkKey'
    WHEN instr(',' || replace(coalesce(permissions, ''), ' ', '') || ',', ',customShortLinkKey,') = 0 THEN permissions || ',customShortLinkKey'
    ELSE permissions
END
WHERE user_id = 1
  AND (
        permissions IS NULL
        OR trim(coalesce(permissions, '')) = ''
        OR instr(',' || replace(coalesce(permissions, ''), ' ', '') || ',', ',customShortLinkKey,') = 0
    );
