ALTER TABLE `user` ADD COLUMN pending_email VARCHAR(255);

UPDATE `user`
SET pending_email = (
    SELECT LOWER(TRIM(b.external_email))
    FROM user_sso_binding b
    WHERE b.user_id = `user`.id
      AND b.external_email IS NOT NULL
      AND TRIM(b.external_email) <> ''
    ORDER BY b.id
    LIMIT 1
)
WHERE (`user`.email IS NULL OR TRIM(`user`.email) = '')
  AND (`user`.pending_email IS NULL OR TRIM(`user`.pending_email) = '')
  AND EXISTS (
    SELECT 1
    FROM user_sso_binding b
    WHERE b.user_id = `user`.id
      AND b.external_email IS NOT NULL
      AND TRIM(b.external_email) <> ''
  );
