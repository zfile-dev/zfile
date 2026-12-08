-- 去重历史脏行: 每个 user_id 仅保留 id 最大的一行, 防止后续唯一约束创建失败.
DELETE FROM user_rule_setting
WHERE user_id IS NOT NULL
  AND id NOT IN (
      SELECT MAX(id) FROM user_rule_setting WHERE user_id IS NOT NULL GROUP BY user_id
  );

-- user_id 唯一索引: 保证一个用户只有一份规则设置, 防止并发 select-then-insert 产生重复行.
CREATE UNIQUE INDEX IF NOT EXISTS idx_user_rule_setting_user_id ON user_rule_setting(user_id);
