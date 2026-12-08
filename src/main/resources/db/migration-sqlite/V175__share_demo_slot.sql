ALTER TABLE share_link ADD COLUMN demo_slot VARCHAR(68);
CREATE UNIQUE INDEX uk_share_link_demo_slot ON share_link (demo_slot);
