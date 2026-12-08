package im.zhaojun.zfile.module.sso;

import im.zhaojun.zfile.core.config.datasource.DataSourceBeanPostProcessor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest(
        classes = UserSsoBindingMigrationIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@DisplayName("V127 用户 SSO 绑定迁移测试")
class UserSsoBindingMigrationIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("同一服务商 subject 和同一用户服务商均受唯一约束保护")
    void migrate_bindingUniqueConstraintsEnforced() {
        jdbcTemplate.update("""
                INSERT INTO sso_config(provider, name, icon, client_id, client_secret, auth_url, token_url,
                                       user_info_url, scope, enabled, order_num, protocol_type,
                                       subject_field, unbound_policy, identity_config_confirmed)
                VALUES ('binding-test', 'Binding Test', 'icon', 'client', 'secret', 'https://example/auth',
                        'https://example/token', 'https://example/user', 'read_user', true, 0,
                        'OAUTH2', 'id', 'BIND_ONLY', true)
                """);
        Integer configId = jdbcTemplate.queryForObject(
                "SELECT id FROM sso_config WHERE provider = 'binding-test'", Integer.class);
        jdbcTemplate.update("""
                INSERT INTO user_sso_binding(user_id, sso_config_id, subject, created_at, updated_at)
                VALUES (10, ?, 'subject-1', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, configId);

        assertThrows(DataAccessException.class, () -> jdbcTemplate.update("""
                INSERT INTO user_sso_binding(user_id, sso_config_id, subject, created_at, updated_at)
                VALUES (11, ?, 'subject-1', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, configId));
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update("""
                INSERT INTO user_sso_binding(user_id, sso_config_id, subject, created_at, updated_at)
                VALUES (10, ?, 'subject-2', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, configId));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @Import(DataSourceBeanPostProcessor.class)
    static class TestApplication {
    }

}