INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'guestHomepageScope', '访客首页策略作用范围', 'fileHome' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'guestHomepageScope');
