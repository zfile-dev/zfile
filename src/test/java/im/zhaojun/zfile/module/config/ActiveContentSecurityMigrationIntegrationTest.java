package im.zhaojun.zfile.module.config;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("可执行内容安全配置完整迁移")
class ActiveContentSecurityMigrationIntegrationTest {

    @TempDir
    private Path tempDir;

    @Test
    @DisplayName("SQLite 升级默认关闭预览且仅授予管理员新权限")
    void migrate_sqlite_shouldPreserveAdminAndRestrictOtherUsers() throws Exception {
        verifyMigration("jdbc:sqlite:" + tempDir.resolve("active-content.db"));
    }

    private void verifyMigration(String url) throws Exception {
        String location = "db/migration-sqlite";
        String userTable = "`user`";
        Flyway.configure().dataSource(url, null, null).locations("classpath:" + location)
                .target("148").load().migrate();
        try (Connection connection = DriverManager.getConnection(url);
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("UPDATE " + userTable + " SET default_permissions = 'upload' WHERE id IN (1, 2)");
            statement.executeUpdate("INSERT INTO " + userTable
                    + " (id, username, nickname, enable, default_permissions) VALUES (91001, 'active-test', 'active-test', TRUE, 'upload')");
            statement.executeUpdate("""
                    INSERT INTO user_storage_source (id, user_id, storage_source_id, root_path, enable, permissions)
                    VALUES (91001, 1, 91001, '/', TRUE, 'upload'),
                           (91002, 1, 91002, '/', TRUE, NULL),
                           (91003, 1, 91003, '/', TRUE, ''),
                           (91004, 1, 91004, '/', TRUE, 'upload,uploadActiveContent'),
                           (91005, 2, 91001, '/', TRUE, 'upload'),
                           (91006, 91001, 91001, '/', TRUE, 'upload')
                    """);
            statement.executeUpdate("""
                    INSERT INTO permission_template (name, permissions, create_time, update_time)
                    VALUES ('active-test', 'upload', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                    """);
        }
        Flyway.configure().dataSource(url, null, null).locations("classpath:" + location)
                .target("150").load().migrate();
        try (Connection connection = DriverManager.getConnection(url);
             Statement statement = connection.createStatement()) {
            assertEquals("false", query(statement, "SELECT value FROM system_config WHERE name = 'allowActiveContentPreview'"));
            assertEquals("upload,uploadActiveContent", query(statement, "SELECT default_permissions FROM " + userTable + " WHERE id = 1"));
            for (int id : new int[]{2, 91001}) {
                assertEquals("upload", query(statement, "SELECT default_permissions FROM " + userTable + " WHERE id = " + id));
            }
            assertEquals("upload,uploadActiveContent", query(statement, "SELECT permissions FROM user_storage_source WHERE id = 91001"));
            for (int id : new int[]{91002, 91003}) {
                assertEquals("uploadActiveContent", query(statement, "SELECT permissions FROM user_storage_source WHERE id = " + id));
            }
            assertEquals("upload,uploadActiveContent", query(statement, "SELECT permissions FROM user_storage_source WHERE id = 91004"));
            for (int id : new int[]{91005, 91006}) {
                assertEquals("upload", query(statement, "SELECT permissions FROM user_storage_source WHERE id = " + id));
            }
            assertEquals("upload", query(statement, "SELECT permissions FROM permission_template WHERE name = 'active-test'"));
            for (String existing : new String[]{"NULL", "''", "'upload, uploadActiveContent'"}) {
                statement.executeUpdate("UPDATE " + userTable + " SET default_permissions = " + existing + " WHERE id = 1");
                ScriptUtils.executeSqlScript(connection,
                        new ClassPathResource(location + "/V150__grant_admin_upload_active_content_permission.sql"));
                assertEquals(existing.startsWith("'upload") ? "upload, uploadActiveContent" : "uploadActiveContent",
                        query(statement, "SELECT default_permissions FROM " + userTable + " WHERE id = 1"));
            }
            assertEquals("upload,uploadActiveContent", query(statement, "SELECT permissions FROM user_storage_source WHERE id = 91001"));
        }
    }

    private String query(Statement statement, String sql) throws Exception {
        try (ResultSet result = statement.executeQuery(sql)) {
            assertTrue(result.next(), sql);
            return result.getString(1);
        }
    }

}