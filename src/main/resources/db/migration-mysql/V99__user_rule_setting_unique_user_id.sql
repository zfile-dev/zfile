-- 去重历史脏行: 每个 user_id 仅保留 id 最大的一行, 防止后续唯一约束创建失败.
DELETE u1
FROM user_rule_setting u1
INNER JOIN user_rule_setting u2
WHERE u1.user_id IS NOT NULL
  AND u1.user_id = u2.user_id
  AND u1.id < u2.id;

-- user_id 唯一索引: 保证一个用户只有一份规则设置, 防止并发 select-then-insert 产生重复行.
ALTER TABLE user_rule_setting ADD UNIQUE KEY `idx_user_rule_setting_user_id` (`user_id`);
