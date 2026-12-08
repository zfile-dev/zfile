-- 全局收藏开关，默认启用；WHERE NOT EXISTS 保证重复执行幂等
INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'favoriteEnabled', '是否启用文件收藏功能', 'true'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'favoriteEnabled');
