ALTER TABLE share_link
    ADD COLUMN ignore_folder_password tinyint(1) NOT NULL DEFAULT 0 COMMENT '是否忽略文件夹密码';
