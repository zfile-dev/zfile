ALTER TABLE storage_source ADD COLUMN mount_path VARCHAR(512);
CREATE UNIQUE INDEX uk_storage_source_mount_path ON storage_source (mount_path);
