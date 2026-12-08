ALTER TABLE access_rule_item ADD COLUMN view_mode VARCHAR(32);

UPDATE access_rule_item item
SET view_mode = 'inaccessible'
FROM access_rule_policy policy
WHERE policy.id = item.policy_id
  AND policy.capability = 'view'
  AND (item.decision = 'deny' OR item.rule_kind <> 'path');
