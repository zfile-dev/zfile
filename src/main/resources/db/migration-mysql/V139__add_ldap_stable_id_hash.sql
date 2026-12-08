ALTER TABLE `ldap_user_binding`
    ADD COLUMN `stable_id_hash` CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL
        COMMENT 'LDAP 稳定用户标识 SHA-256' AFTER `stable_id`,
    DROP INDEX `uk_ldap_user_binding_config_stable_id`,
    ADD UNIQUE KEY `uk_ldap_user_binding_config_stable_id_hash` (`config_id`, `stable_id_hash`);
