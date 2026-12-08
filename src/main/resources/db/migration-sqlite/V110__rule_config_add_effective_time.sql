alter table password_config add column effective_start_time datetime;
alter table password_config add column effective_end_time datetime;

alter table readme_config add column effective_start_time datetime;
alter table readme_config add column effective_end_time datetime;

alter table filter_config add column effective_start_time datetime;
alter table filter_config add column effective_end_time datetime;
