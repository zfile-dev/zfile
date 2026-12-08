ALTER TABLE access_rule_policy ADD COLUMN check_inaccessible_children_on_delete BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE access_rule_policy ADD COLUMN check_upload_children_on_move_rename BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE access_rule_policy ADD COLUMN check_upload_children_on_copy BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE access_rule_policy ADD COLUMN check_path_children_on_folder_operations BOOLEAN NOT NULL DEFAULT TRUE;
