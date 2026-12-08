package im.zhaojun.zfile.module.config;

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
 * V142、V143 迁移业务结果测试。
 *
 * @author zhaojun
 */
@DisplayName("V142/V143 权限与站点版权迁移测试")
class SiteCopyrightAndUploadPermissionMigrationIntegrationTest {

    @TempDir
    private Path tempDir;

    @Test
    @DisplayName("V142 应回填三类权限记录且保持已有权限幂等")
    void migrate_uploadOverwritePermission_shouldBackfillLegacyRows() throws Exception {
        String jdbcUrl = "jdbc:sqlite:" + tempDir.resolve("permission-migration.db");
        migrateTo(jdbcUrl, "141");

        try (Connection connection = DriverManager.getConnection(jdbcUrl);
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    insert into user (id, username, nickname, password, enable, create_time, default_permissions)
                    values (91001, 'migration-upload', 'migration-upload', null, 1, datetime('now'), 'preview, upload'),
                           (91002, 'migration-existing', 'migration-existing', null, 1, datetime('now'), 'upload,uploadOverwrite'),
                           (91003, 'migration-unrelated', 'migration-unrelated', null, 1, datetime('now'), 'preview')
                    """);
            statement.executeUpdate("""
                    insert into user_storage_source
                        (id, user_id, storage_source_id, root_path, enable, permissions)
                    values (91001, 91001, 1, '/', 1, 'upload'),
                           (91002, 91002, 1, '/', 1, 'upload, uploadOverwrite'),
                           (91003, 91003, 1, '/', 1, 'preview')
                    """);
            statement.executeUpdate("""
                    insert into permission_template (name, permissions, create_time, update_time)
                    values ('migration-upload', 'preview, upload', datetime('now'), datetime('now')),
                           ('migration-existing', 'upload,uploadOverwrite', datetime('now'), datetime('now')),
                           ('migration-unrelated', 'preview', datetime('now'), datetime('now'))
                    """);
        }

        migrateTo(jdbcUrl, null);

        try (Connection connection = DriverManager.getConnection(jdbcUrl);
             Statement statement = connection.createStatement()) {
            assertEquals("preview, upload,uploadOverwrite", queryString(statement,
                    "select default_permissions from user where id = 91001"));
            assertEquals("upload,uploadOverwrite", queryString(statement,
                    "select default_permissions from user where id = 91002"));
            assertEquals("preview", queryString(statement,
                    "select default_permissions from user where id = 91003"));

            assertEquals("upload,uploadOverwrite", queryString(statement,
                    "select permissions from user_storage_source where id = 91001"));
            assertEquals("upload, uploadOverwrite", queryString(statement,
                    "select permissions from user_storage_source where id = 91002"));
            assertEquals("preview", queryString(statement,
                    "select permissions from user_storage_source where id = 91003"));

            assertEquals("preview, upload,uploadOverwrite", queryString(statement,
                    "select permissions from permission_template where name = 'migration-upload'"));
            assertEquals("upload,uploadOverwrite", queryString(statement,
                    "select permissions from permission_template where name = 'migration-existing'"));
            assertEquals("preview", queryString(statement,
                    "select permissions from permission_template where name = 'migration-unrelated'"));
        }
    }

    @Test
    @DisplayName("V143 应插入默认版权配置且不重复")
    void migrate_siteCopyright_shouldInsertDefaultConfigsOnce() throws Exception {
        String jdbcUrl = "jdbc:sqlite:" + tempDir.resolve("copyright-migration.db");
        migrateTo(jdbcUrl, "142");
        migrateTo(jdbcUrl, null);

        try (Connection connection = DriverManager.getConnection(jdbcUrl);
             Statement statement = connection.createStatement()) {
            assertEquals(1, queryInt(statement,
                    "select count(*) from system_config where name = 'loginCopyright'"));
            assertEquals(1, queryInt(statement,
                    "select count(*) from system_config where name = 'homeCopyright'"));
            assertEquals("© {{year}} ZFile. All rights reserved.", queryString(statement,
                    "select value from system_config where name = 'loginCopyright'"));
            assertEquals("Powered by [ZFile](https://github.com/zfile-dev/zfile)", queryString(statement,
                    "select value from system_config where name = 'homeCopyright'"));
        }
    }

    private void migrateTo(String jdbcUrl, String target) {
        var configuration = Flyway.configure()
                .dataSource(jdbcUrl, null, null)
                .locations("classpath:db/migration-sqlite")
                .outOfOrder(true);
        if (target != null) {
            configuration.target(target);
        }
        configuration.load().migrate();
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