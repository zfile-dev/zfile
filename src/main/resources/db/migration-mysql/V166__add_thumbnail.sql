INSERT INTO system_config (name, title, value) VALUES
('thumbnailEnabled', '缩略图服务端生成总开关', 'true'),
('thumbnailFormats', '生成缩略图的源文件格式', '["JPEG","PNG","GIF","BMP","WEBP","AVIF","HEIC","TIFF"]'),
('thumbnailMaxEdge', '缩略图长边像素', '480'),
('thumbnailImageMinSizeKb', '小于该大小（KB）的图片直接显示原图，0 表示全部生成缩略图', '64'),
('thumbnailImageMaxSizeMb', '图片缩略图源文件上限（MB）', '20'),
('thumbnailPdfMaxSizeMb', 'PDF 缩略图源文件上限（MB）', '20'),
('thumbnailMaxConcurrency', '图片和视频缩略图最大同时生成数', '2'),
('thumbnailCacheMaxSizeMb', '缩略图缓存空间上限（MB）', '1024'),
('thumbnailCachePath', '缩略图缓存目录，为空时使用数据目录下的默认目录', ''),
('thumbnailVideoSeekPercent', '视频缩略图取帧位置（时长百分比）', '10'),
('thumbnailVideoMaxResolution', '视频缩略图分辨率上限（短边像素），0 表示不限制', '2160'),
('thumbnailTimeoutSeconds', '单个缩略图生成时限（秒）', '30');

CREATE TABLE IF NOT EXISTS `thumbnail_storage_setting`
(
    `storage_id` INT NOT NULL PRIMARY KEY COMMENT '存储源 ID',
    `enabled`    BIT NOT NULL COMMENT '是否为该存储源生成缩略图'
) DEFAULT CHARSET = utf8mb4
    COMMENT = '存储源缩略图设置';
