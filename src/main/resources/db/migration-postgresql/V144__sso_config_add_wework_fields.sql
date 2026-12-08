alter table sso_config add column wework_corp_id varchar(255);
alter table sso_config add column wework_agent_id varchar(64);
alter table sso_config add column wework_corp_secret varchar(255);
alter table sso_config add column wework_scope varchar(32);

comment on column sso_config.wework_corp_id is '企业微信企业 ID';
comment on column sso_config.wework_agent_id is '企业微信应用 ID';
comment on column sso_config.wework_corp_secret is '企业微信应用密钥';
comment on column sso_config.wework_scope is '企业微信授权范围';
