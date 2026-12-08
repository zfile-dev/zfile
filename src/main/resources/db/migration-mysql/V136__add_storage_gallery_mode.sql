alter table storage_source
    add column gallery_mode varchar(32) not null default 'OFF' comment '画廊自动切换模式',
    add column gallery_auto_ratio int not null default 70 comment '自动进入画廊的图片占比阈值',
    add column gallery_auto_min_image_count int not null default 3 comment '自动进入画廊的最少图片数量';

update storage_source
set gallery_mode = case
    when default_switch_to_img_mode = true then 'STORAGE'
    else 'OFF'
end;
