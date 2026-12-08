package im.zhaojun.zfile.module.storage;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 存储源画廊模式迁移集成测试。
 *
 * @author zhaojun
 */
@DisplayName("V136 存储源画廊模式迁移测试")
class GalleryModeMigrationIntegrationTest {

    @TempDir
    private Path tempDir;

    @Test
    @DisplayName("旧图片模式开关应迁移为画廊模式并补齐默认阈值")
    void migrate_legacyGalleryFlag_shouldBackfillGalleryPolicy() throws Exception {
        String jdbcUrl = "jdbc:sqlite:" + tempDir.resolve("gallery-mode-migration.db");
        Flyway.configure()
                .dataSource(jdbcUrl, null, null)
                .locations("classpath:db/migration-sqlite")
                .outOfOrder(true)
                .target("135")
                .load()
                .migrate();

        try (Connection connection = DriverManager.getConnection(jdbcUrl);
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    insert into storage_source
                        (id, name, `key`, type, default_switch_to_img_mode)
                    values
                        (91001, 'legacy-on', 'legacy-on', 'local', 1),
                        (91002, 'legacy-off', 'legacy-off', 'local', 0),
                        (91003, 'legacy-null', 'legacy-null', 'local', null)
                    """);
        }

        Flyway.configure()
                .dataSource(jdbcUrl, null, null)
                .locations("classpath:db/migration-sqlite")
                .outOfOrder(true)
                .load()
                .migrate();

        try (Connection connection = DriverManager.getConnection(jdbcUrl);
             Statement statement = connection.createStatement()) {
            assertEquals("STORAGE", queryString(statement,
                    "select gallery_mode from storage_source where id = 91001"));
            assertEquals("OFF", queryString(statement,
                    "select gallery_mode from storage_source where id = 91002"));
            assertEquals("OFF", queryString(statement,
                    "select gallery_mode from storage_source where id = 91003"));
            assertEquals(3, queryInt(statement,
                    "select count(*) from storage_source "
                            + "where gallery_auto_ratio = 70 and gallery_auto_min_image_count = 3"));
        }
    }

    private String queryString(Statement statement, String sql) throws Exception {
        try (ResultSet resultSet = statement.executeQuery(sql)) {
            return resultSet.next() ? resultSet.getString(1) : null;
        }
    }

    private int queryInt(Statement statement, String sql) throws Exception {
        try (ResultSet resultSet = statement.executeQuery(sql)) {
            return resultSet.next() ? resultSet.getInt(1) : 0;
        }
    }

}