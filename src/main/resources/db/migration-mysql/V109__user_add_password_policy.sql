-- 密码策略全局配置：最低强度（默认 3=较强）、过期天数（默认 0=不限制）、历史不可重复次数（默认 3）、最少位数（默认 8）
INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'passwordMinStrength', '密码最低强度', '3' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'passwordMinStrength');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'passwordExpireDays', '密码过期天数', '0' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'passwordExpireDays');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'passwordHistoryCount', '密码历史不可重复次数', '3' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'passwordHistoryCount');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'passwordMinLength', '密码最少位数', '8' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'passwordMinLength');

-- 密码最后修改时间（过期判断基线）与历史密码（JSON: [{"hash","salt"}]）
ALTER TABLE `user` ADD COLUMN password_update_time DATETIME NULL COMMENT '密码最后修改时间';
ALTER TABLE `user` ADD COLUMN password_history TEXT NULL COMMENT '历史密码(JSON)';

-- 已设密码的真实账号回填为升级时刻，过期倒计时从升级开始，避免启用过期策略时历史账号被立即判过期
UPDATE `user` SET password_update_time = NOW() WHERE password IS NOT NULL AND password <> '';
