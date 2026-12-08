ALTER TABLE ldap_user_binding
    ADD COLUMN stable_id_hash varchar(64) NULL;

DROP INDEX uk_ldap_user_binding_config_stable_id;

CREATE UNIQUE INDEX uk_ldap_user_binding_config_stable_id_hash
    ON ldap_user_binding(config_id, stable_id_hash);
