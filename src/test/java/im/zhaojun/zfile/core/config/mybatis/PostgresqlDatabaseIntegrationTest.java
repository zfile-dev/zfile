package im.zhaojun.zfile.core.config.mybatis;

import im.zhaojun.zfile.testutil.DisposableDatabaseGuard;
import im.zhaojun.zfile.core.config.datasource.DataSourceBeanPostProcessor;
import im.zhaojun.zfile.module.dashboard.mapper.DashboardTrendMapper;
import im.zhaojun.zfile.module.log.mapper.DownloadLogMapper;
import im.zhaojun.zfile.module.log.model.entity.DownloadLog;
import im.zhaojun.zfile.module.registration.mapper.RegistrationEmailCodeMapper;
import im.zhaojun.zfile.module.registration.mapper.RegistrationInviteCodeMapper;
import im.zhaojun.zfile.module.sso.mapper.SsoConfigMapper;
import im.zhaojun.zfile.module.sso.mapper.UserSsoBindingMapper;
import im.zhaojun.zfile.module.user.mapper.UserMapper;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@Tag("external")
@EnabledIfSystemProperty(named = "zfile.test.postgresql.url", matches = ".+")
@ActiveProfiles("test")
@SpringBootTest(
        classes = PostgresqlDatabaseIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Transactional
@DisplayName("PostgreSQL 数据库集成测试")
class PostgresqlDatabaseIntegrationTest {

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private DashboardTrendMapper dashboardTrendMapper;

    @Autowired
    private DownloadLogMapper downloadLogMapper;

    @Autowired
    private RegistrationEmailCodeMapper registrationEmailCodeMapper;

    @Autowired
    private RegistrationInviteCodeMapper registrationInviteCodeMapper;

    @Autowired
    private SsoConfigMapper ssoConfigMapper;

    @Autowired
    private UserSsoBindingMapper userSsoBindingMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) throws java.sql.SQLException {
        DisposableDatabaseGuard.requireEmptySchema(
                System.getProperty("zfile.test.postgresql.url"),
                System.getProperty("zfile.test.postgresql.username", "zfile"),
                System.getProperty("zfile.test.postgresql.password", "zfile_test"));
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        registry.add("spring.datasource.url", () -> System.getProperty("zfile.test.postgresql.url"));
        registry.add("spring.datasource.username",
                () -> System.getProperty("zfile.test.postgresql.username", "zfile"));
        registry.add("spring.datasource.password",
                () -> System.getProperty("zfile.test.postgresql.password", "zfile_test"));
        registry.add("spring.flyway.enabled", () -> true);
    }

    @Test
    @DisplayName("保留 user 表名时可查询用户")
    void userMapper_reservedTableName() {
        assertEquals(2, userMapper.findIdByUsername("guest"));
        assertFalse(dashboardTrendMapper.countDailyNewUser(
                "2000-01-01 00:00:00", UserConstant.VIRTUAL_USER_IDS).isEmpty());
        assertNotNull(dashboardTrendMapper.countDailyNewShare("2000-01-01 00:00:00"));
        assertNotNull(dashboardTrendMapper.countDailyNewShortLink("2000-01-01 00:00:00"));
    }

    @Test
    @DisplayName("下载日志可写入并按自增主键读回")
    void downloadLogMapper_postgresqlInsert() {
        DownloadLog downloadLog = new DownloadLog();
        downloadLog.setDownloadType("directLink");
        downloadLog.setPath("/postgresql-test.txt");
        downloadLog.setStorageKey("postgresql-test");
        downloadLog.setStorageName("PostgreSQL 测试");
        downloadLog.setCreateTime(new Date());
        downloadLogMapper.insert(downloadLog);

        assertEquals("postgresql-test", downloadLogMapper.selectById(downloadLog.getId()).getStorageKey());
    }

    @Test
    @DisplayName("邮箱验证码使用 PostgreSQL upsert")
    void registrationEmailCodeMapper_upsert() {
        Date now = new Date();
        registrationEmailCodeMapper.upsertPending(
                "postgresql-test@example.com", "token-1", "hash-1", "salt-1", now, "127.0.0.1", now);
        registrationEmailCodeMapper.upsertPending(
                "postgresql-test@example.com", "token-2", "hash-2", "salt-2", now, "127.0.0.1", now);

        var result = registrationEmailCodeMapper.findByEmail("postgresql-test@example.com");
        assertNotNull(result);
        assertEquals("token-2", result.getRequestToken());
    }

    @Test
    @DisplayName("布尔字段条件兼容 PostgreSQL")
    void booleanColumnMappers_postgresqlQueries() {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        Integer configId = jdbcTemplate.queryForObject("""
                insert into sso_config(provider, name, icon, client_id, client_secret, auth_url, token_url,
                                       user_info_url, scope, enabled, order_num, protocol_type,
                                       subject_field, unbound_policy, identity_config_confirmed)
                values (?, 'PostgreSQL SSO', 'icon', 'client', 'secret', 'https://example/auth',
                        'https://example/token', 'https://example/user', 'openid', true, 0,
                        'OAUTH2', 'id', 'BIND_ONLY', true)
                returning id
                """, Integer.class, "postgresql-sso-" + suffix);
        int userId = -configId;
        jdbcTemplate.update("""
                insert into user_sso_binding(user_id, sso_config_id, subject, created_at, updated_at)
                values (?, ?, ?, current_timestamp, current_timestamp)
                """, userId, configId, "subject-" + suffix);

        assertEquals(1, ssoConfigMapper.findAllLoginItems().stream()
                .filter(item -> item.getProvider().equals("postgresql-sso-" + suffix))
                .count());
        assertEquals(1, userSsoBindingMapper.countEnabledOtherBindings(userId, -1));

        Integer batchId = jdbcTemplate.queryForObject("""
                insert into registration_invite_batch(name, max_uses_per_code, enabled, create_time)
                values (?, 1, true, current_timestamp)
                returning id
                """, Integer.class, "PostgreSQL invite " + suffix);
        Integer codeId = jdbcTemplate.queryForObject("""
                insert into registration_invite_code(batch_id, code_hash, masked_code, revoked)
                values (?, ?, '****test', false)
                returning id
                """, Integer.class, batchId, suffix);

        assertEquals(1, registrationInviteCodeMapper.consume(codeId, new Date()));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @MapperScan(basePackageClasses = {
            UserMapper.class,
            DashboardTrendMapper.class,
            DownloadLogMapper.class,
            RegistrationEmailCodeMapper.class,
            RegistrationInviteCodeMapper.class,
            SsoConfigMapper.class,
            UserSsoBindingMapper.class
    })
    @Import({
            DataSourceBeanPostProcessor.class,
            MyDatabaseIdProvider.class
    })
    static class TestApplication {
    }

}