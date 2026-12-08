package im.zhaojun.zfile.module.favorite;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import im.zhaojun.zfile.core.config.mybatis.MyDatabaseIdProvider;
import im.zhaojun.zfile.module.favorite.mapper.FileFavoriteMapper;
import im.zhaojun.zfile.module.favorite.service.FavoriteQueryService;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 文件收藏绝对路径迁移集成测试。
 *
 * @author zhaojun
 */
@DisplayName("V135 文件收藏绝对路径迁移测试")
class FavoriteAbsolutePathMigrationIntegrationTest {

    @TempDir
    private Path tempDir;

    @Test
    @DisplayName("历史相对路径按当前用户根路径回填为存储源绝对路径")
    void migrate_relativePath_shouldBackfillAbsolutePath() throws Exception {
        String jdbcUrl = "jdbc:sqlite:" + tempDir.resolve("favorite-migration.db");
        Flyway.configure()
                .dataSource(jdbcUrl, null, null)
                .locations("classpath:db/migration-sqlite")
                .outOfOrder(true)
                .target("134")
                .load()
                .migrate();

        try (Connection connection = DriverManager.getConnection(jdbcUrl);
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    insert into user_storage_source
                        (user_id, storage_source_id, root_path, enable, permissions)
                    values (90001, 90011, '/team', 1, 'preview')
                    """);
            statement.executeUpdate("""
                    insert into file_favorite
                        (id, user_id, storage_id, file_path, path_hash, file_name, file_type, create_time)
                    values
                        (501, 90001, 90011, '/docs/a.txt', 'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa',
                         'a.txt', 'FILE', current_timestamp),
                        (502, 90001, 90011, 'docs/a.txt', 'cccccccccccccccccccccccccccccccc',
                         'duplicate-a.txt', 'FILE', current_timestamp),
                        (503, 90002, 90011, 'orphan/b.txt', 'bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb',
                         'b.txt', 'FILE', current_timestamp)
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
            assertEquals("/team/docs/a.txt", queryString(statement,
                    "select file_path from file_favorite where user_id = 90001"));
            assertEquals(1, queryInt(statement,
                    "select count(*) from file_favorite where user_id = 90001 and file_path = '/team/docs/a.txt'"));
            assertEquals("/orphan/b.txt", queryString(statement,
                    "select file_path from file_favorite where user_id = 90002"));
            assertEquals(1, queryInt(statement,
                    "select count(*) from pragma_table_info('file_favorite') where name = 'path_hash'"));
            assertEquals(1, queryInt(statement,
                    "select count(*) from sqlite_master "
                            + "where type = 'index' and name = 'idx_file_favorite_user_storage_path'"));
            statement.executeUpdate("""
                    insert into file_favorite
                        (user_id, storage_id, file_path, path_hash, file_name, file_type, create_time)
                    values (90001, 90011, '/team/docs/new.txt', 'ffffffffffffffffffffffffffffffff',
                            'new.txt', 'FILE', current_timestamp)
                    """);
            assertThrows(SQLException.class, () -> statement.executeUpdate("""
                    insert into file_favorite
                        (user_id, storage_id, file_path, path_hash, file_name, file_type, create_time)
                    values (90001, 90011, '/team/docs/new.txt', 'ffffffffffffffffffffffffffffffff',
                            'new.txt', 'FILE', current_timestamp)
                    """));
        }
        var dataSource = new UnpooledDataSource("org.sqlite.JDBC", jdbcUrl, null, null);
        var config = new MybatisConfiguration();
        config.setDatabaseId(new MyDatabaseIdProvider().getDatabaseId(dataSource));
        config.setEnvironment(new Environment("favorites", new JdbcTransactionFactory(), dataSource));
        config.addMapper(FileFavoriteMapper.class);
        try (var session = new MybatisSqlSessionFactoryBuilder().build(config).openSession()) {
            var lookup = new FavoriteQueryService(session.getMapper(FileFavoriteMapper.class));
            assertEquals(Map.of("/team/docs/a.txt", 501), lookup.findIdsByPaths(90001, 90011,
                    List.of("/team/docs/a.txt", "/docs/a.txt", "/orphan/b.txt")));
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