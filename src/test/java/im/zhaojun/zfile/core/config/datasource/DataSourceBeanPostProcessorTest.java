package im.zhaojun.zfile.core.config.datasource;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.flyway.autoconfigure.FlywayProperties;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 数据源 Bean 后置处理器测试.
 *
 * @author zhaojun
 */
@DisplayName("数据源 Bean 后置处理器测试")
class DataSourceBeanPostProcessorTest {

    private final DataSourceBeanPostProcessor processor = new DataSourceBeanPostProcessor();

    @TempDir
    Path temporaryDirectory;

    @ParameterizedTest(name = "configured={0}")
    @NullSource
    @ValueSource(strings = "1048576")
    @DisplayName("SQLite 未配置 journal_size_limit 时限制为 64 MiB，已配置时保留配置值")
    void sqliteDataSource_journalSizeLimit(String configured) throws Exception {
        try (HikariDataSource dataSource = new HikariDataSource()) {
            dataSource.setJdbcUrl("jdbc:sqlite:" + temporaryDirectory.resolve("zfile.db"));
            if (configured != null) {
                dataSource.addDataSourceProperty("journal_size_limit", configured);
            }

            processor.postProcessBeforeInitialization(dataSource, "dataSource");

            try (Connection connection = dataSource.getConnection();
                 Statement statement = connection.createStatement();
                 ResultSet resultSet = statement.executeQuery("PRAGMA journal_size_limit")) {
                resultSet.next();
                assertEquals(configured == null ? 67_108_864L : 1_048_576L, resultSet.getLong(1));
            }
        }
    }

    @Nested
    @DisplayName("Flyway 配置")
    class FlywayConfigurationTest {

        @Test
        @DisplayName("MySQL 应设置迁移目录并强制使用 InnoDB")
        void configureFlyway_mysql_shouldUseInnodb() {
            FlywayProperties properties = new FlywayProperties();

            processor.configureFlyway(properties, "jdbc:mysql://127.0.0.1:3306/zfile");

            assertEquals(List.of("classpath:db/migration-mysql"), properties.getLocations());
            assertEquals(List.of(DataSourceBeanPostProcessor.MYSQL_FLYWAY_INIT_SQL), properties.getInitSqls());
        }

        @Test
        @DisplayName("MySQL 应保留已有连接初始化语句并在最后强制使用 InnoDB")
        void configureFlyway_mysqlWithExistingInitSql_shouldAppendInnodb() {
            FlywayProperties properties = new FlywayProperties();
            properties.setInitSqls(List.of("SET SESSION sql_mode='STRICT_TRANS_TABLES';"));

            processor.configureFlyway(properties, "jdbc:mysql://127.0.0.1:3306/zfile");

            assertEquals(List.of(
                    "SET SESSION sql_mode='STRICT_TRANS_TABLES';",
                    DataSourceBeanPostProcessor.MYSQL_FLYWAY_INIT_SQL), properties.getInitSqls());
        }

        @Test
        @DisplayName("MySQL 已配置 InnoDB 初始语句时不应重复添加")
        void configureFlyway_mysqlWithInnodbInitSql_shouldNotDuplicate() {
            FlywayProperties properties = new FlywayProperties();
            properties.setInitSqls(List.of(DataSourceBeanPostProcessor.MYSQL_FLYWAY_INIT_SQL));

            processor.configureFlyway(properties, "jdbc:mysql://127.0.0.1:3306/zfile");

            assertEquals(List.of(DataSourceBeanPostProcessor.MYSQL_FLYWAY_INIT_SQL), properties.getInitSqls());
        }

        @Test
        @DisplayName("SQLite 和 PostgreSQL 不应添加 MySQL 连接初始化语句")
        void configureFlyway_nonMysql_shouldNotAddMysqlInitSql() {
            FlywayProperties sqliteProperties = new FlywayProperties();
            FlywayProperties postgresqlProperties = new FlywayProperties();

            processor.configureFlyway(sqliteProperties, "jdbc:sqlite:/data/zfile.db");
            processor.configureFlyway(postgresqlProperties, "jdbc:postgresql://127.0.0.1:5432/zfile");

            assertTrue(sqliteProperties.getInitSqls().isEmpty());
            assertTrue(postgresqlProperties.getInitSqls().isEmpty());
        }

    }

}