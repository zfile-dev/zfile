package im.zhaojun.zfile.module.user;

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

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 真实 Flyway 迁移链执行后的账号邮箱安全表结构与 permission_config 表删除校验。
 *
 * @author zhaojun
 */
@SpringBootTest(
        classes = SchemaMigrationIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@DisplayName("数据库迁移结果测试")
class SchemaMigrationIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("找回密码默认关闭且邮件模板完整")
    void migrate_defaultConfigAndTemplatesCreated() {
        String enabled = jdbcTemplate.queryForObject(
                "SELECT value FROM system_config WHERE name = 'passwordResetEnabled'", String.class);
        Integer templateCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM mail_template WHERE type IN ('EMAIL_BIND_CODE', 'PASSWORD_RESET_CODE')",
                Integer.class);

        assertEquals("false", enabled);
        assertEquals(2, templateCount);
    }

    @Test
    @DisplayName("WebDAV 匿名访问配置行已删除")
    void migrate_webdavAllowAnonymousConfigRemoved() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM system_config WHERE name = 'webdavAllowAnonymous'", Integer.class);

        assertEquals(0, count);
    }

    @Test
    @DisplayName("移动端文件大小与文档区配置行已删除")
    void migrate_mobileShowSizeAndShowDocumentConfigRemoved() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM system_config WHERE name IN ('mobileShowSize', 'showDocument')", Integer.class);

        assertEquals(0, count);
    }

    @Test
    @DisplayName("会话持久化开关配置行已删除")
    void migrate_sessionPersistentEnabledConfigRemoved() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM system_config WHERE name = 'sessionPersistentEnabled'", Integer.class);

        assertEquals(0, count);
    }

    @Test
    @DisplayName("未使用的账号、头像、直链按钮、悬浮菜单、登录验证与 WebDAV 账号配置行已删除")
    void migrate_unusedSystemConfigKeysRemoved() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM system_config WHERE name IN ('username', 'password', 'avatar', "
                        + "'allowPathLinkAnonAccess', 'enableHoverMenu', 'loginImgVerify', 'loginVerifyMode', "
                        + "'showLinkBtn', 'webdavUsername', 'webdavPassword')",
                Integer.class);

        assertEquals(0, count);
    }

    @Test
    @DisplayName("验证码表已创建")
    void migrate_codeTableCreated() throws SQLException {
        assertTrue(tableExists("account_email_code"));
    }

    @Test
    @DisplayName("permission_config 表已删除")
    void migrate_permissionConfigTableDropped() throws SQLException {
        assertFalse(tableExists("permission_config"));
    }

    @Test
    @DisplayName("storage_source 已移除 search_ignore_case、enable_cache 和 auto_refresh_cache 列")
    void migrate_storageSourceLegacySearchAndCacheColumnsDropped() throws SQLException {
        assertFalse(columnExists("storage_source", "search_ignore_case"));
        assertFalse(columnExists("storage_source", "enable_cache"));
        assertFalse(columnExists("storage_source", "auto_refresh_cache"));
    }

    private boolean tableExists(String tableName) throws SQLException {
        try (Connection connection = Objects.requireNonNull(jdbcTemplate.getDataSource()).getConnection();
             ResultSet tables = connection.getMetaData().getTables(
                     connection.getCatalog(), null, tableName, new String[] {"TABLE"})) {
            return tables.next();
        }
    }

    private boolean columnExists(String tableName, String columnName) throws SQLException {
        try (Connection connection = Objects.requireNonNull(jdbcTemplate.getDataSource()).getConnection();
             ResultSet columns = connection.getMetaData().getColumns(
                     connection.getCatalog(), null, tableName, columnName)) {
            return columns.next();
        }
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @Import(DataSourceBeanPostProcessor.class)
    static class TestApplication {
    }

}