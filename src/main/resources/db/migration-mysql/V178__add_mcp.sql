INSERT INTO system_config (`name`, `title`, `value`)
VALUES ('mcpEnabled', '启用 MCP 服务', 'false'),
       ('mcpScopes', 'MCP 已启用的功能分档', '["file:read","admin:read"]');

CREATE TABLE mcp_key (
    id integer auto_increment primary key,
    user_id integer NOT NULL,
    name varchar(64) NOT NULL,
    key_prefix varchar(32) NOT NULL,
    key_hint varchar(16) NOT NULL,
    key_hash varchar(64) NOT NULL,
    create_time datetime NOT NULL,
    last_used_time datetime,
    CONSTRAINT uk_mcp_key_user_id UNIQUE (user_id)
);

CREATE UNIQUE INDEX uk_mcp_key_hash ON mcp_key (key_hash);
