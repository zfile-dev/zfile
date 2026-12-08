ALTER TABLE ldap_user_binding
    ADD COLUMN stable_id_hash varchar(64) NULL;

ALTER TABLE ldap_user_binding
    DROP CONSTRAINT uk_ldap_user_binding_config_stable_id;

ALTER TABLE ldap_user_binding
    ADD CONSTRAINT uk_ldap_user_binding_config_stable_id_hash UNIQUE (config_id, stable_id_hash);
