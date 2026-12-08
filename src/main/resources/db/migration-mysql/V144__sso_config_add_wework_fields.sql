ALTER TABLE `sso_config`
    ADD COLUMN `wework_corp_id` VARCHAR(255) NULL COMMENT '企业微信企业 ID' AFTER `client_secret`,
    ADD COLUMN `wework_agent_id` VARCHAR(64) NULL COMMENT '企业微信应用 ID' AFTER `wework_corp_id`,
    ADD COLUMN `wework_corp_secret` VARCHAR(255) NULL COMMENT '企业微信应用密钥' AFTER `wework_agent_id`,
    ADD COLUMN `wework_scope` VARCHAR(32) NULL COMMENT '企业微信授权范围' AFTER `wework_corp_secret`;
