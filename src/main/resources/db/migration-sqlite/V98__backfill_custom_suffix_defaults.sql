-- 回填初装环境下 customVideoSuffix / customImageSuffix / customAudioSuffix / customTextSuffix
-- 的 NULL 默认值，与前端 zfile-vue-pro/src/constant/index.ts 的 fileTypeMap 对齐。
-- 仅在 value IS NULL 时 UPDATE，保留管理员已自定义的值（包括手动清空的空字符串）。

UPDATE system_config
SET `value` = 'gif,jpg,jpeg,png,bmp,webp,ico,svg,avif'
WHERE `name` = 'customImageSuffix' AND `value` IS NULL;

UPDATE system_config
SET `value` = 'mp4,webm,m3u8,mkv'
WHERE `name` = 'customVideoSuffix' AND `value` IS NULL;

UPDATE system_config
SET `value` = 'mp3,wav,ogg,aac,flac,m4a'
WHERE `name` = 'customAudioSuffix' AND `value` IS NULL;

UPDATE system_config
SET `value` = 'txt,md,log,json,xml,yml,yaml,toml,ini,properties,html,css,scss,sass,less,js,ts,py,java,kt,go,rs,c,cpp,h,php,rb,sh,bat,sql,gitignore'
WHERE `name` = 'customTextSuffix' AND `value` IS NULL;
