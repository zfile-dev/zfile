ALTER TABLE mcp_key RENAME TO mcp_key_previous;
DROP INDEX uk_mcp_key_hash;

CREATE TABLE mcp_key (
    id integer primary key autoincrement,
    user_id integer NOT NULL,
    name varchar(64) NOT NULL,
    key_prefix varchar(32) NOT NULL,
    key_hint varchar(16) NOT NULL,
    key_hash varchar(64) NOT NULL,
    create_time datetime NOT NULL,
    last_used_time datetime,
    grant_json TEXT,
    expires_at BIGINT NOT NULL DEFAULT 0,
    enabled BOOLEAN NOT NULL DEFAULT FALSE,
    revoked BOOLEAN NOT NULL DEFAULT TRUE,
    revision INTEGER NOT NULL DEFAULT 1
);

CREATE UNIQUE INDEX uk_mcp_key_hash ON mcp_key (key_hash);
CREATE INDEX idx_mcp_key_owner ON mcp_key (user_id, revoked);

INSERT INTO mcp_key (id, user_id, name, key_prefix, key_hint, key_hash, create_time, last_used_time)
SELECT id, user_id, name, key_prefix, key_hint, key_hash, create_time, last_used_time FROM mcp_key_previous;
DROP TABLE mcp_key_previous;

INSERT INTO system_config (name, title, value)
VALUES ('mcpAccessPolicy', 'MCP 个人密钥策略', '{"access":"off","users":[],"limit":3,"days":90,"allowWrite":false}'),
       ('mcpAuditMode', 'MCP 调用审计记录范围', 'all'),
       ('mcpAuditRetentionDays', 'MCP 调用审计保留天数', '90');
