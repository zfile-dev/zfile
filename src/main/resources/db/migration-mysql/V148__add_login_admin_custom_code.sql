INSERT INTO system_config (name, title, value)
SELECT 'loginCustomCss', '登录页自定义 CSS', '' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'loginCustomCss');

INSERT INTO system_config (name, title, value)
SELECT 'loginCustomJs', '登录页自定义 JS', '' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'loginCustomJs');

INSERT INTO system_config (name, title, value)
SELECT 'adminCustomCss', '管理后台自定义 CSS', '' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'adminCustomCss');

INSERT INTO system_config (name, title, value)
SELECT 'adminCustomJs', '管理后台自定义 JS', '' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'adminCustomJs');
