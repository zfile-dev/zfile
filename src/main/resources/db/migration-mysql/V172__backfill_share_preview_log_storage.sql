-- 日志字段继承建库字符集，分享表可能使用另一种排序规则；比较时沿用分享 key 的规则和索引。
SELECT CHARACTER_SET_NAME, COLLATION_NAME
INTO @zfile_share_key_charset, @zfile_share_key_collation
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME = 'share_link'
  AND COLUMN_NAME = 'share_key';

SET @zfile_share_key_match = CONCAT(
    'share_link.share_key = CONVERT(download_log.share_key USING ',
    @zfile_share_key_charset, ') COLLATE ', @zfile_share_key_collation
);
SET @zfile_backfill_log_storage = CONCAT(
    'UPDATE download_log SET storage_key = (',
    'SELECT share_link.storage_key FROM share_link WHERE ', @zfile_share_key_match,
    ') WHERE storage_key IS NULL AND EXISTS (',
    'SELECT 1 FROM share_link WHERE ', @zfile_share_key_match,
    ' AND share_link.storage_key IS NOT NULL AND share_link.storage_key <> '''')'
);

PREPARE zfile_backfill_log_storage_statement FROM @zfile_backfill_log_storage;
EXECUTE zfile_backfill_log_storage_statement;
DEALLOCATE PREPARE zfile_backfill_log_storage_statement;
SET @zfile_share_key_charset = NULL,
    @zfile_share_key_collation = NULL,
    @zfile_share_key_match = NULL,
    @zfile_backfill_log_storage = NULL;
