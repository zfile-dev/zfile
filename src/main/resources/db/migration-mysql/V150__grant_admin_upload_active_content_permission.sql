-- 新增「上传可执行内容」权限（uploadActiveContent）：默认不授予任何普通用户。
-- 仅为管理员（ID 固定为 1）补齐，避免升级后管理员失去上传 HTML/SVG 的能力；其余用户需要时由管理员在权限管理中显式勾选。

-- 补齐管理员 user.default_permissions
UPDATE user
SET default_permissions = CASE WHEN default_permissions IS NULL OR default_permissions = ''
    THEN 'uploadActiveContent' ELSE CONCAT(default_permissions, ',uploadActiveContent') END
WHERE id = 1
  AND (default_permissions IS NULL OR CONCAT(',', REPLACE(default_permissions, ' ', ''), ',') NOT LIKE '%,uploadActiveContent,%');

-- 补齐管理员 user_storage_source.permissions
UPDATE user_storage_source
SET permissions = CASE WHEN permissions IS NULL OR permissions = ''
    THEN 'uploadActiveContent' ELSE CONCAT(permissions, ',uploadActiveContent') END
WHERE user_id = 1
  AND (permissions IS NULL OR CONCAT(',', REPLACE(permissions, ' ', ''), ',') NOT LIKE '%,uploadActiveContent,%');
