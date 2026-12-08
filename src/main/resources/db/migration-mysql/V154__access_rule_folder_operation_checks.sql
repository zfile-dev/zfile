ALTER TABLE access_rule_policy
    ADD COLUMN check_inaccessible_children_on_delete BOOLEAN NOT NULL DEFAULT TRUE COMMENT '删除目录时检查禁止访问的文件子项',
    ADD COLUMN check_upload_children_on_move_rename BOOLEAN NOT NULL DEFAULT TRUE COMMENT '移动或重命名目录时检查子项上传规则',
    ADD COLUMN check_upload_children_on_copy BOOLEAN NOT NULL DEFAULT FALSE COMMENT '复制目录时检查子项上传规则',
    ADD COLUMN check_path_children_on_folder_operations BOOLEAN NOT NULL DEFAULT TRUE COMMENT '目录操作时检查路径规则限制的子项';
