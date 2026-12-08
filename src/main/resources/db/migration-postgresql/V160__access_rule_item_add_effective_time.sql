ALTER TABLE access_rule_item
    ADD COLUMN effective_start_time TIMESTAMP,
    ADD COLUMN effective_end_time TIMESTAMP;
