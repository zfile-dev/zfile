UPDATE `user`
SET `pending_email` = NULL
WHERE `pending_email` IS NOT NULL
  AND `email` IS NOT NULL
  AND `email_verified` = true;
