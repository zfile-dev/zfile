ALTER TABLE storage_source ADD COLUMN mount_path VARCHAR(512) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin;
CREATE UNIQUE INDEX uk_storage_source_mount_path ON storage_source (mount_path);
