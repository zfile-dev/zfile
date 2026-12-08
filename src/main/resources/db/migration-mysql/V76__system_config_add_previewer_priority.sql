INSERT INTO system_config (`name`, `title`, `value`)
SELECT 'previewerPriority', '预览器优先级', '{"video":0,"audio":0,"image":0,"pdf":0,"text":1,"office":2,"three3d":3,"kkfileview":4}'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM system_config WHERE `name` = 'previewerPriority');
