INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'proxyTestTargetUrl', '网络代理连通性测试目标地址', 'https://www.google.com/generate_204'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'proxyTestTargetUrl');
