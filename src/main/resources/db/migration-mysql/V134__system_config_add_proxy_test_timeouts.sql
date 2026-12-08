INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'proxyTestConnectTimeoutSecond', '网络代理连通性测试连接超时秒数', '5'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'proxyTestConnectTimeoutSecond');

INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'proxyTestReadTimeoutSecond', '网络代理连通性测试响应超时秒数', '10'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE name = 'proxyTestReadTimeoutSecond');
