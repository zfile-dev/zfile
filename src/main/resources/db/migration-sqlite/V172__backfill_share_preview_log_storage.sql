UPDATE download_log
SET storage_key = (
    SELECT share_link.storage_key
    FROM share_link
    WHERE share_link.share_key = download_log.share_key
)
WHERE storage_key IS NULL
  AND EXISTS (
      SELECT 1
      FROM share_link
      WHERE share_link.share_key = download_log.share_key
        AND share_link.storage_key IS NOT NULL
        AND share_link.storage_key <> ''
  );
