alter table storage_source
    add column gallery_mode varchar(32) not null default 'OFF',
    add column gallery_auto_ratio integer not null default 70,
    add column gallery_auto_min_image_count integer not null default 3;

update storage_source
set gallery_mode = case
    when default_switch_to_img_mode = true then 'STORAGE'
    else 'OFF'
end;

comment on column storage_source.gallery_mode is '画廊自动切换模式';
comment on column storage_source.gallery_auto_ratio is '自动进入画廊的图片占比阈值';
comment on column storage_source.gallery_auto_min_image_count is '自动进入画廊的最少图片数量';
