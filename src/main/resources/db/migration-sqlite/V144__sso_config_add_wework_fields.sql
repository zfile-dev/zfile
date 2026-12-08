ALTER TABLE sso_config ADD COLUMN wework_corp_id varchar(255) null;
ALTER TABLE sso_config ADD COLUMN wework_agent_id varchar(64) null;
ALTER TABLE sso_config ADD COLUMN wework_corp_secret varchar(255) null;
ALTER TABLE sso_config ADD COLUMN wework_scope varchar(32) null;
