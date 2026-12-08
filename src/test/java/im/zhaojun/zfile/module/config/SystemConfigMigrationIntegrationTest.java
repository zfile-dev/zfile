package im.zhaojun.zfile.module.config;

import im.zhaojun.zfile.core.config.datasource.DataSourceBeanPostProcessor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 系统配置数据库迁移集成测试，断言迁移后 system_config 的数据结果。
 *
 * @author zhaojun
 */
@SpringBootTest(
        classes = SystemConfigMigrationIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@DisplayName("系统配置数据库迁移测试")
class SystemConfigMigrationIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("新增可信代理配置并展开历史默认请求头")
    void migrate_clientIpConfigCreatedAndLegacyHeadersExpanded() {
        String trustedProxyCidrs = jdbcTemplate.queryForObject(
                "SELECT value FROM system_config WHERE name = 'trustedProxyCidrs'", String.class);
        String clientIpHeaders = jdbcTemplate.queryForObject(
                "SELECT value FROM system_config WHERE name = 'customClientIpHeaders'", String.class);

        assertEquals("0.0.0.0/0\n::/0", trustedProxyCidrs);
        assertEquals(String.join("\n",
                "CF-Connecting-IP",
                "EO-Connecting-IP",
                "True-Client-IP",
                "X-Forwarded-For",
                "X-Real-IP",
                "Proxy-Client-IP",
                "WL-Proxy-Client-IP",
                "HTTP_CLIENT_IP",
                "HTTP_X_FORWARDED_FOR"), clientIpHeaders);
    }

    @Test
    @DisplayName("旧布尔配置迁移为全部存储源模式")
    void migrate_legacyBooleanConvertedToAllMode() {
        String rootViewMode = jdbcTemplate.queryForObject(
                "SELECT value FROM system_config WHERE name = 'rootViewMode'",
                String.class);
        Integer legacyConfigCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM system_config WHERE name = 'rootShowStorage'",
                Integer.class);

        assertEquals("all", rootViewMode);
        assertEquals(0, legacyConfigCount);
    }

    @Test
    @DisplayName("页头布局初始化为双栏")
    void migrate_headerLayoutInitializedToDual() {
        String headerLayout = jdbcTemplate.queryForObject(
                "SELECT value FROM system_config WHERE name = 'headerLayout'", String.class);

        assertEquals("dual", headerLayout);
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @Import(DataSourceBeanPostProcessor.class)
    static class TestApplication {
    }

}