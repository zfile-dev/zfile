-- 从 customKkFileViewSuffix 存量配置中移除逗号分隔的 `ts` token。
-- 背景：前端 zfile-vue-pro/src/constant/index.ts 已将 `ts` 从 kkfileview 后缀表删除
-- （`ts` 与 text 文本编辑器后缀冲突，TypeScript 源码应走文本预览，MPEG-TS 视频放弃自动识别）。
-- 本脚本同步清理数据库中管理员可能已自定义的存量值，避免前端常量与 DB 配置不一致。
--
-- 安全性：
--   1. 仅命中 name = 'customKkFileViewSuffix' 单行。
--   2. 前后补逗号后精确匹配整 token ',ts,'，不会误伤 tsv / tsx / dts 等含 "ts" 子串的后缀。
--   3. LIKE 守卫保证仅在确实含 `ts` token 时才改写，幂等、可重复执行。
--   4. 嵌套两层 REPLACE 处理相邻重复 token（如 ts,ts）的极端情况。

UPDATE system_config
SET `value` = TRIM(BOTH ',' FROM
        REPLACE(
            REPLACE(CONCAT(',', `value`, ','), ',ts,', ','),
            ',ts,', ','
        )
    )
WHERE `name` = 'customKkFileViewSuffix'
  AND `value` IS NOT NULL
  AND CONCAT(',', `value`, ',') LIKE '%,ts,%';
