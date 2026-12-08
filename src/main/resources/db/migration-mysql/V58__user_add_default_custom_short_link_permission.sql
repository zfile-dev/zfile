-- 为管理员默认补齐自定义短链权限（customShortLinkKey）

-- 补齐 user.default_permissions 中的 customShortLinkKey
UPDATE user
SET default_permissions = CASE
    WHEN default_permissions IS NULL OR default_permissions = '' THEN 'customShortLinkKey'
    WHEN CONCAT(',', REPLACE(IFNULL(default_permissions, ''), ' ', ''), ',') NOT LIKE '%,customShortLinkKey,%'
        THEN CONCAT_WS(',', NULLIF(default_permissions, ''), 'customShortLinkKey')
    ELSE default_permissions
END
WHERE id = 1
  AND (
        default_permissions IS NULL
        OR default_permissions = ''
        OR CONCAT(',', REPLACE(IFNULL(default_permissions, ''), ' ', ''), ',') NOT LIKE '%,customShortLinkKey,%'
    );

-- 补齐 user_storage_source.permissions 中的 customShortLinkKey
UPDATE user_storage_source
SET permissions = CASE
    WHEN permissions IS NULL OR permissions = '' THEN 'customShortLinkKey'
    WHEN CONCAT(',', REPLACE(IFNULL(permissions, ''), ' ', ''), ',') NOT LIKE '%,customShortLinkKey,%'
        THEN CONCAT_WS(',', NULLIF(permissions, ''), 'customShortLinkKey')
    ELSE permissions
END
WHERE user_id = 1
  AND (
        permissions IS NULL
        OR permissions = ''
        OR CONCAT(',', REPLACE(IFNULL(permissions, ''), ' ', ''), ',') NOT LIKE '%,customShortLinkKey,%'
    );
