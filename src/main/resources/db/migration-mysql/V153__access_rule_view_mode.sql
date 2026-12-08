ALTER TABLE access_rule_item ADD COLUMN view_mode VARCHAR(32) NULL COMMENT '浏览规则隐藏方式';

UPDATE access_rule_item item
JOIN access_rule_policy policy ON policy.id = item.policy_id
SET item.view_mode = 'inaccessible'
WHERE policy.capability = 'view' AND (item.decision = 'deny' OR item.rule_kind <> 'path');
