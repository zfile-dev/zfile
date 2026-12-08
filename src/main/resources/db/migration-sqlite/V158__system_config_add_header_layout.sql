INSERT INTO system_config (name, title, value)
SELECT 'headerLayout', '前台页头布局', 'dual'
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'headerLayout');
