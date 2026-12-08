-- 存储源网络出站代理已抽取为独立代理池(network_proxy), RestClientParam 不再内联 proxyType/proxyHost/proxyPort/proxyUsername/proxyPassword,
-- 改为单行 proxyId 引用代理池. 此处清理删字段后残留的孤儿 EAV 配置行(旧版本写入的内联代理配置).
delete from storage_source_config
where name in ('proxyType', 'proxyHost', 'proxyPort', 'proxyUsername', 'proxyPassword');
