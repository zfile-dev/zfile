-- 用户密码改用 PBKDF2 哈希（含算法、迭代次数、盐和摘要），长度超过旧的 32 位 MD5
ALTER TABLE `user`
    MODIFY COLUMN `password` varchar(255) NULL COMMENT '用户密码';
