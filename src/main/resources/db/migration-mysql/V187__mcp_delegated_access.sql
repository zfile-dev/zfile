ALTER TABLE mcp_key DROP INDEX uk_mcp_key_user_id;

ALTER TABLE mcp_key ADD COLUMN grant_json TEXT;
ALTER TABLE mcp_key ADD COLUMN expires_at BIGINT NOT NULL DEFAULT 0;
ALTER TABLE mcp_key ADD COLUMN enabled BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE mcp_key ADD COLUMN revoked BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE mcp_key ADD COLUMN revision INTEGER NOT NULL DEFAULT 1;
CREATE INDEX idx_mcp_key_owner ON mcp_key (user_id, revoked);

INSERT INTO system_config (`name`, `title`, `value`)
VALUES ('mcpAccessPolicy', 'MCP 个人密钥策略', '{"access":"off","users":[],"limit":3,"days":90,"allowWrite":false}'),
       ('mcpAuditMode', 'MCP 调用审计记录范围', 'all'),
       ('mcpAuditRetentionDays', 'MCP 调用审计保留天数', '90');
