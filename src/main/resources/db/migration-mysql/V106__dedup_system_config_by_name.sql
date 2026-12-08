-- 清理 system_config 中同名(name)重复行
-- 历史原因: R__data.sql(Flyway repeatable migration)在版本来回切换时因 checksum 变化反复执行,
--           且旧版使用裸 INSERT 无防重, 导致同一 name 出现多行, findByName 的 selectOne 抛 TooManyResultsException.
-- 保留策略: value 非空优先, 再取 id 最大者.
--           与 SystemConfigLoader.findAll 遍历"后者覆盖"的生效语义一致(取 MAX id),
--           同时保住 rsaHexKey 等仅在较小 id 行才有值的密钥(有值优先).
-- 写法: 用聚合函数(MAX+CASE+COALESCE)计算每个 name 要保留的 id, 不用窗口函数, 兼容 MySQL 5.7(无 ROW_NUMBER).
--       MySQL 不允许 DELETE 直接在子查询中引用目标表, 用派生表 keep 包裹强制物化以规避.
--       COALESCE 第二参 MAX(id) 在每个分组必非空, keep_id 不会为 NULL, 避免 NOT IN 的 NULL 陷阱.
DELETE FROM system_config
WHERE id NOT IN (
    SELECT keep_id FROM (
        SELECT COALESCE(MAX(CASE WHEN `value` IS NOT NULL AND `value` <> '' THEN id END), MAX(id)) AS keep_id
        FROM system_config
        GROUP BY `name`
    ) keep
);
