ALTER TABLE `user` ADD COLUMN `pending_email` varchar(255) NULL;

UPDATE `user` u
JOIN (
    SELECT user_id, MIN(LOWER(TRIM(external_email))) AS pending_email
    FROM `user_sso_binding`
    WHERE external_email IS NOT NULL AND TRIM(external_email) <> ''
    GROUP BY user_id
) b ON b.user_id = u.id
SET u.pending_email = b.pending_email
WHERE (u.email IS NULL OR TRIM(u.email) = '')
  AND (u.pending_email IS NULL OR TRIM(u.pending_email) = '');
