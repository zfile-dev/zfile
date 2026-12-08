package im.zhaojun.zfile.module.share;

import im.zhaojun.zfile.module.share.migration.ShareLinkSingleFolderRootMigration;
import im.zhaojun.zfile.testutil.DisposableDatabaseGuard;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * V161–V163 分享权限、分享匿名访问与单文件夹分享根目录迁移业务结果测试。
 *
 * @author zhaojun
 */
@DisplayName("V161–V163 分享迁移测试")
class ShareLinkMigrationIntegrationTest {

    @TempDir
    private Path tempDir;

    @Test
    @DisplayName("V161 应按迁移时创建者在该存储源的权限回填分享权限")
    void migrate_sharePermission_shouldBackfillFromCreatorPermission() throws Exception {
        verifySharePermissionMigration("jdbc:sqlite:" + tempDir.resolve("share-permission-migration.db"), null, null,
                "sqlite");
    }

    /**
     * 库的默认排序规则与 utf8mb4 默认排序规则不同时（如以 utf8mb4_unicode_ci 建库的 MySQL 5.7），
     * storage_source 与 share_link 的存储源 key 排序规则不一致，该用例同时覆盖这种情况。
     */
    @Test
    @Tag("external")
    @EnabledIfSystemProperty(named = "zfile.test.share-migration.mysql-jdbc-url", matches = ".+")
    @DisplayName("MySQL 的 V161 应按迁移时创建者在该存储源的权限回填分享权限")
    void migrate_mysqlSharePermission_shouldBackfillFromCreatorPermission() throws Exception {
        String url = System.getProperty("zfile.test.share-migration.mysql-jdbc-url");
        String username = System.getProperty("zfile.test.share-migration.username");
        String password = System.getProperty("zfile.test.share-migration.password");
        DisposableDatabaseGuard.requireEmptySchema(url, username, password);
        verifySharePermissionMigration(url, username, password, "mysql");
    }

    private void verifySharePermissionMigration(String jdbcUrl, String username, String password, String dialect)
            throws Exception {
        // V160 只修改访问规则表且开源版不包含，停在两个版本都有的 V159
        migrateTo(jdbcUrl, username, password, dialect, "159");

        try (Connection connection = DriverManager.getConnection(jdbcUrl, username, password);
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    insert into storage_source (id, name, type, `key`, enable)
                    values (92001, 'migration-a', 'local', 'mig-a', 1),
                           (92002, 'migration-b', 'local', 'mig-b', 1)
                    """);
            statement.executeUpdate("""
                    insert into user_storage_source
                        (id, user_id, storage_source_id, root_path, enable, permissions)
                    values (92001, 92001, 92001, '/', 1, 'preview, download,batchDownload'),
                           (92002, 92002, 92001, '/', 1, 'batchDownload,packageDownload,preview'),
                           (92003, 92003, 92001, '/', 1, 'copyDownloadLink'),
                           (92004, 92001, 92002, '/', 1, 'packageDownload, download')
                    """);
            statement.executeUpdate("""
                    insert into share_link (share_key, storage_key, share_path, share_item, create_date, share_type, user_id)
                    values ('mig-full', 'mig-a', '/', '[]', current_timestamp, 'FILE', 92001),
                           ('mig-nodl', 'mig-a', '/', '[]', current_timestamp, 'FILE', 92002),
                           ('mig-like', 'mig-a', '/', '[]', current_timestamp, 'FILE', 92003),
                           ('mig-other', 'mig-b', '/', '[]', current_timestamp, 'FILE', 92001),
                           ('mig-nouser', 'mig-a', '/', '[]', current_timestamp, 'FILE', 92999),
                           ('mig-nostore', 'mig-gone', '/', '[]', current_timestamp, 'FILE', 92001)
                    """);
        }

        migrateTo(jdbcUrl, username, password, dialect, null);

        try (Connection connection = DriverManager.getConnection(jdbcUrl, username, password);
             Statement statement = connection.createStatement()) {
            assertEquals("1,1,1,0", queryPermission(statement, "mig-full"));
            assertEquals("1,0,0,0", queryPermission(statement, "mig-nodl"));
            assertEquals("0,0,0,0", queryPermission(statement, "mig-like"));
            assertEquals("0,1,0,1", queryPermission(statement, "mig-other"));
            assertEquals("0,0,0,0", queryPermission(statement, "mig-nouser"));
            assertEquals("0,0,0,0", queryPermission(statement, "mig-nostore"));
        }
    }

    @Test
    @DisplayName("V162 应插入默认允许匿名访问分享的配置")
    void migrate_shareAllowAnonymous_shouldInsertDefaultConfig() throws Exception {
        String jdbcUrl = "jdbc:sqlite:" + tempDir.resolve("share-anonymous-migration.db");
        migrateTo(jdbcUrl, null);

        try (Connection connection = DriverManager.getConnection(jdbcUrl);
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(
                     "select count(*), max(value) from system_config where name = 'shareAllowAnonymous'")) {
            resultSet.next();
            assertEquals(1, resultSet.getInt(1));
            assertEquals("true", resultSet.getString(2));
        }
    }

    @Test
    @DisplayName("V163 应把只含一个文件夹条目的分享改为以该文件夹为根目录，其余分享保持原样")
    void migrate_singleFolderShare_shouldUseFolderAsRoot() throws Exception {
        String jdbcUrl = "jdbc:sqlite:" + tempDir.resolve("share-folder-root-migration.db");
        migrateTo(jdbcUrl, "162");

        try (Connection connection = DriverManager.getConnection(jdbcUrl);
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    insert into share_link (share_key, storage_key, share_path, share_item, create_date, share_type, user_id)
                    values ('root-folder', 'local', '/users/demo/', '[{"name":"docs","type":"FOLDER"}]', datetime('now'), 'FOLDER', 1),
                           ('root-file', 'local', '/users/demo/', '[{"name":"a.txt","type":"FILE"}]', datetime('now'), 'FILE', 1),
                           ('root-multi', 'local', '/users/demo/', '[{"name":"docs","type":"FOLDER"},{"name":"a.txt","type":"FILE"}]', datetime('now'), 'MULTIPLE', 1),
                           ('root-legacy', 'local', '/users/demo/docs', '[]', datetime('now'), 'FOLDER', 1),
                           ('root-broken', 'local', '/users/demo/', 'not-json', datetime('now'), 'FOLDER', 1)
                    """);
        }

        migrateTo(jdbcUrl, null);

        try (Connection connection = DriverManager.getConnection(jdbcUrl);
             Statement statement = connection.createStatement()) {
            assertEquals("/users/demo/docs|[]", queryPathAndItem(statement, "root-folder"));
            assertEquals("/users/demo/|[{\"name\":\"a.txt\",\"type\":\"FILE\"}]", queryPathAndItem(statement, "root-file"));
            assertEquals("/users/demo/|[{\"name\":\"docs\",\"type\":\"FOLDER\"},{\"name\":\"a.txt\",\"type\":\"FILE\"}]",
                    queryPathAndItem(statement, "root-multi"));
            assertEquals("/users/demo/docs|[]", queryPathAndItem(statement, "root-legacy"));
            assertEquals("/users/demo/|not-json", queryPathAndItem(statement, "root-broken"));
        }
    }

    private void migrateTo(String jdbcUrl, String target) {
        migrateTo(jdbcUrl, null, null, "sqlite", target);
    }

    private void migrateTo(String jdbcUrl, String username, String password, String dialect, String target) {
        var configuration = Flyway.configure()
                .dataSource(jdbcUrl, username, password)
                .locations("classpath:db/migration-" + dialect)
                .javaMigrations(new ShareLinkSingleFolderRootMigration())
                .outOfOrder(true);
        if (target != null) {
            configuration.target(target);
        }
        configuration.load().migrate();
    }

    private String queryPathAndItem(Statement statement, String shareKey) throws Exception {
        try (ResultSet resultSet = statement.executeQuery(
                "select share_path || '|' || share_item from share_link where share_key = '" + shareKey + "'")) {
            return resultSet.next() ? resultSet.getString(1) : null;
        }
    }

    private String queryPermission(Statement statement, String shareKey) throws Exception {
        try (ResultSet resultSet = statement.executeQuery("""
                select allow_preview, allow_download, allow_batch_download, allow_package_download
                from share_link where share_key = '%s'
                """.formatted(shareKey))) {
            if (!resultSet.next()) {
                return null;
            }
            return resultSet.getInt(1) + "," + resultSet.getInt(2) + "," + resultSet.getInt(3) + ","
                    + resultSet.getInt(4);
        }
    }

}