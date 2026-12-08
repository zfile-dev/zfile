package im.zhaojun.zfile.module.config;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 自定义页面代码配置的空库迁移与升级验证。
 */
@DisplayName("自定义页面代码配置迁移")
class CustomCodeConfigMigrationIntegrationTest {

    @Nested
    @DisplayName("SQLite")
    class SqliteTest {

        @TempDir
        Path tempDir;

        @Test
        @DisplayName("空库完整迁移和升级应创建独立配置并保留文件页代码")
        void migrate_sqlite_shouldInitializeScopesAndPreserveExistingCode() throws Exception {
            verifyMigration("jdbc:sqlite:" + tempDir.resolve("custom-code.db"));
        }

    }

    private void verifyMigration(String url) throws Exception {
        Flyway.configure().dataSource(url, null, null).locations("classpath:db/migration-sqlite")
                .target("147").load().migrate();
        try (Connection connection = DriverManager.getConnection(url)) {
            String fileCss = ".file::before { content: '文件'; }";
            String fileJs = "window.fileReady = true;";
            updateCode(connection, "customCss", fileCss);
            updateCode(connection, "customJs", fileJs);

            Flyway flyway = Flyway.configure().dataSource(url, null, null)
                    .locations("classpath:db/migration-sqlite").load();
            flyway.migrate();
            assertEquals(Map.of(
                    "customCss", fileCss,
                    "customJs", fileJs,
                    "loginCustomCss", "",
                    "loginCustomJs", "",
                    "adminCustomCss", "",
                    "adminCustomJs", ""
            ), readCode(connection));

            updateCode(connection, "loginCustomJs", "window.loginReady = true;");
            assertEquals(0, flyway.migrate().migrationsExecuted);
            assertEquals("window.loginReady = true;", readCode(connection).get("loginCustomJs"));
        }
    }

    private void updateCode(Connection connection, String key, String code) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE system_config SET value = ? WHERE name = ?")) {
            statement.setString(1, code);
            statement.setString(2, key);
            assertEquals(1, statement.executeUpdate());
        }
    }

    private Map<String, String> readCode(Connection connection) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT name, value FROM system_config WHERE name IN "
                        + "('customCss', 'customJs', 'loginCustomCss', 'loginCustomJs', 'adminCustomCss', 'adminCustomJs')");
             ResultSet rows = statement.executeQuery()) {
            Map<String, String> values = new LinkedHashMap<>();
            while (rows.next()) {
                values.put(rows.getString(1), rows.getString(2));
            }
            return values;
        }
    }

}