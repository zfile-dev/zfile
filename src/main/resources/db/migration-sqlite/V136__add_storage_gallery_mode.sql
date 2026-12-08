alter table storage_source
    add column gallery_mode varchar(32) not null default 'OFF';

alter table storage_source
    add column gallery_auto_ratio integer not null default 70;

alter table storage_source
    add column gallery_auto_min_image_count integer not null default 3;

update storage_source
set gallery_mode = case
    when default_switch_to_img_mode = true then 'STORAGE'
    else 'OFF'
end;
