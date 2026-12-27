CREATE TABLE file_icon_asset (
    hash VARCHAR(64) PRIMARY KEY,
    content MEDIUMBLOB NOT NULL,
    byte_size INTEGER NOT NULL,
    expires_at BIGINT
);

INSERT INTO system_config (name, title, value)
VALUES ('fileIconConfig', '文件图标', '{"version":1,"icons":{},"extensions":{}}');
