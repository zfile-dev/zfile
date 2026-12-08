CREATE TEMP TABLE zfile_download_time_validation (
    invalid_count INTEGER CONSTRAINT valid_download_log_timestamp CHECK (invalid_count = 0)
);

INSERT INTO zfile_download_time_validation
SELECT COUNT(*)
FROM download_log
WHERE typeof(create_time) = 'text'
  AND (
      length(create_time) NOT IN (19, 23)
      OR strftime('%Y-%m-%d %H:%M:%S', create_time) IS NULL
      OR strftime('%Y-%m-%d %H:%M:%S', create_time) != substr(create_time, 1, 19)
      OR (length(create_time) = 23 AND substr(create_time, 20, 4) NOT GLOB '.[0-9][0-9][0-9]')
  );

UPDATE download_log
SET create_time = CAST(strftime('%s', create_time, 'utc') AS INTEGER) * 1000
    + CAST(substr(strftime('%f', create_time), 4, 3) AS INTEGER)
WHERE typeof(create_time) = 'text';

DROP TABLE zfile_download_time_validation;
