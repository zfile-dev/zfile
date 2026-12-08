alter table short_link
    add column user_id integer;

create index if not exists idx_short_link_user_id_create_date on short_link(user_id, create_date);
