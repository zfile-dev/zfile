ALTER TABLE access_rule_item ADD COLUMN view_mode VARCHAR(32);

UPDATE access_rule_item
SET view_mode = 'inaccessible'
WHERE policy_id IN (SELECT id FROM access_rule_policy WHERE capability = 'view')
  AND (decision = 'deny' OR rule_kind <> 'path');
