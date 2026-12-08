package im.zhaojun.zfile.module.log;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DisplayName("下载日志数据迁移")
class DownloadLogMigrationIntegrationTest {

    @TempDir
    private Path tempDir;

    @Test
    @DisplayName("文本时间转换后保留毫秒和本地日期，整数时间与空值保持不变")
    void migrate_shouldPreserveDatesAndRestoreOrdering() throws Exception {
        String url = prepareDatabase("valid.db");
        long laterTime = epoch("2026-11-07 15:04:16.123");
        try (Connection connection = DriverManager.getConnection(url);
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("INSERT INTO download_log (id, create_time) VALUES (1, '2026-09-15 04:56:36.084')");
            statement.executeUpdate("INSERT INTO download_log (id, create_time) VALUES (2, " + laterTime + ")");
            statement.executeUpdate("INSERT INTO download_log (id, create_time) VALUES (3, '2026-09-15 06:56:59')");
            statement.executeUpdate("INSERT INTO download_log (id, create_time) VALUES (4, NULL)");
        }

        migrate(url);

        try (Connection connection = DriverManager.getConnection(url);
             Statement statement = connection.createStatement()) {
            assertEquals(epoch("2026-09-15 04:56:36.084"), queryLong(statement,
                    "SELECT create_time FROM download_log WHERE id = 1"));
            assertEquals(laterTime, queryLong(statement, "SELECT create_time FROM download_log WHERE id = 2"));
            assertEquals(epoch("2026-09-15 06:56:59.000"), queryLong(statement,
                    "SELECT create_time FROM download_log WHERE id = 3"));
            assertEquals(1, queryLong(statement, "SELECT COUNT(*) FROM download_log WHERE create_time IS NULL"));
            assertEquals(3, queryLong(statement,
                    "SELECT COUNT(*) FROM download_log WHERE typeof(create_time) = 'integer'"));
            assertEquals(2, queryLong(statement, "SELECT id FROM download_log ORDER BY create_time DESC LIMIT 1"));
            assertEquals("2026-09-15", queryString(statement,
                    "SELECT strftime('%Y-%m-%d', create_time / 1000, 'unixepoch', 'localtime') "
                            + "FROM download_log WHERE id = 1"));
            assertEquals(0, queryLong(statement,
                    "SELECT COUNT(*) FROM sqlite_temp_master WHERE name = 'zfile_download_time_validation'"));
        }
    }

    @Test
    @DisplayName("存在不可解析的文本时间时中止迁移，已有数据不变")
    void migrate_invalidText_shouldAbortBeforeUpdates() throws Exception {
        String url = prepareDatabase("invalid.db");
        try (Connection connection = DriverManager.getConnection(url);
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("INSERT INTO download_log (id, create_time) VALUES (1, '2026-09-15 04:56:36.084')");
            statement.executeUpdate("INSERT INTO download_log (id, create_time) VALUES (2, 'not-a-date')");
        }

        assertThrows(FlywayException.class, () -> migrate(url));

        try (Connection connection = DriverManager.getConnection(url);
             Statement statement = connection.createStatement()) {
            assertEquals("2026-09-15 04:56:36.084", queryString(statement,
                    "SELECT create_time FROM download_log WHERE id = 1"));
            assertEquals("not-a-date", queryString(statement, "SELECT create_time FROM download_log WHERE id = 2"));
        }
    }

    @Test
    @DisplayName("按现有分享关系回填缺失存储源，保留已有key与名称快照")
    void migrate_shouldRecoverStorageFromShareWithoutOverwritingExistingData() throws Exception {
        String url = prepareDatabase("storage.db");
        try (Connection connection = DriverManager.getConnection(url);
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("INSERT INTO share_link VALUES (1, 'share-a', 'local'), (2, 'share-empty', NULL)");
            statement.executeUpdate("""
                    INSERT INTO download_log (id, share_key, storage_key, storage_name) VALUES
                        (1, 'share-a', NULL, '历史名称'),
                        (2, 'share-a', 'original', NULL),
                        (3, 'share-deleted', NULL, NULL),
                        (4, 'share-empty', NULL, NULL),
                        (5, NULL, NULL, NULL)
                    """);
        }

        migrate(url);

        try (Connection connection = DriverManager.getConnection(url);
             Statement statement = connection.createStatement()) {
            assertEquals("local", queryString(statement, "SELECT storage_key FROM download_log WHERE id = 1"));
            assertEquals("历史名称", queryString(statement, "SELECT storage_name FROM download_log WHERE id = 1"));
            assertEquals("original", queryString(statement, "SELECT storage_key FROM download_log WHERE id = 2"));
            assertEquals(3, queryLong(statement,
                    "SELECT COUNT(*) FROM download_log WHERE id IN (3, 4, 5) AND storage_key IS NULL"));
            assertEquals(5, queryLong(statement, "SELECT COUNT(*) FROM download_log"));
        }
    }

    private String prepareDatabase(String name) throws Exception {
        String url = "jdbc:sqlite:" + tempDir.resolve(name);
        try (Connection connection = DriverManager.getConnection(url);
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE TABLE download_log (id INTEGER PRIMARY KEY, create_time DATETIME, share_key TEXT, storage_key TEXT, storage_name TEXT)");
        }
        try (Connection connection = DriverManager.getConnection(url);
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE TABLE share_link (id INTEGER PRIMARY KEY, share_key TEXT UNIQUE, storage_key TEXT)");
        }
        return url;
    }

    private void migrate(String url) {
        Flyway.configure().dataSource(url, null, null)
                .locations("classpath:db/migration-sqlite")
                .baselineOnMigrate(true).baselineVersion("170").target("172")
                .load().migrate();
    }

    private long epoch(String value) {
        return LocalDateTime.parse(value, DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS"))
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    private long queryLong(Statement statement, String sql) throws Exception {
        try (ResultSet result = statement.executeQuery(sql)) {
            result.next();
            return result.getLong(1);
        }
    }

    private String queryString(Statement statement, String sql) throws Exception {
        try (ResultSet result = statement.executeQuery(sql)) {
            result.next();
            return result.getString(1);
        }
    }

}