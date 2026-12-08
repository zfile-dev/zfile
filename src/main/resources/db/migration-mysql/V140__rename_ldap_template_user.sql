UPDATE `user`
SET `nickname` = 'LDAP 新用户默认权限'
WHERE `id` = -1
  AND `username` = 'ldap-template';
