ALTER TABLE access_rule_item
    ADD COLUMN effective_start_time DATETIME NULL COMMENT '访问规则生效起始时间, 为空表示无起始限制',
    ADD COLUMN effective_end_time DATETIME NULL COMMENT '访问规则生效结束时间, 为空表示永不过期';
