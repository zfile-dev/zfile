ALTER TABLE "user" ADD COLUMN pending_email varchar(255);

UPDATE "user" u
SET pending_email = b.pending_email
FROM (
    SELECT user_id, MIN(LOWER(TRIM(external_email))) AS pending_email
    FROM user_sso_binding
    WHERE external_email IS NOT NULL AND TRIM(external_email) <> ''
    GROUP BY user_id
) b
WHERE u.id = b.user_id
  AND (u.email IS NULL OR TRIM(u.email) = '')
  AND (u.pending_email IS NULL OR TRIM(u.pending_email) = '');
