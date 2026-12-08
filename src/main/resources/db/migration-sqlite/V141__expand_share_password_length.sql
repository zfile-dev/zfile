ALTER TABLE share_link RENAME TO share_link_old;

CREATE TABLE share_link
(
    id                     integer primary key autoincrement,
    share_key              varchar(255),
    password               varchar(20),
    expire_date            datetime,
    storage_key            varchar(255),
    share_path             text,
    share_item             text,
    create_date            datetime,
    share_type              varchar(20),
    user_id                integer,
    download_count         integer default 0,
    access_count           integer default 0,
    ignore_folder_password integer not null default 0
);

INSERT INTO share_link (
    id, share_key, password, expire_date, storage_key, share_path, share_item,
    create_date, share_type, user_id, download_count, access_count, ignore_folder_password
)
SELECT
    id, share_key, password, expire_date, storage_key, share_path, share_item,
    create_date, share_type, user_id, download_count, access_count, ignore_folder_password
FROM share_link_old;

DROP TABLE share_link_old;

CREATE UNIQUE INDEX idx_share_key ON share_link (share_key);
