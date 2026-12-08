package im.zhaojun.zfile.core.config.datasource;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.sqlite.SQLiteConnection;

import javax.sql.DataSource;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link SqliteImmediateTransactionManager} 测试. 连接池只有一个连接，另一个不经过连接池、不等待锁的连接用来判断写锁是否被占用.
 *
 * @author zhaojun
 */
@DisplayName("SQLite 读写事务开始时获取写锁")
class SqliteImmediateTransactionManagerIntegrationTest {

    @TempDir
    Path temporaryDirectory;

    private String jdbcUrl;

    private HikariDataSource dataSource;

    private JdbcTemplate jdbcTemplate;

    private SqliteImmediateTransactionManager transactionManager;

    @BeforeEach
    void setUp() {
        jdbcUrl = "jdbc:sqlite:" + temporaryDirectory.resolve("test.db");
        dataSource = new HikariDataSource();
        dataSource.setJdbcUrl(jdbcUrl);
        dataSource.setMaximumPoolSize(1);
        dataSource.addDataSourceProperty("journal_mode", "WAL");
        dataSource.addDataSourceProperty("busy_timeout", "300");
        jdbcTemplate = new JdbcTemplate(dataSource);
        jdbcTemplate.execute("create table counter (id integer primary key, value integer not null)");
        jdbcTemplate.update("insert into counter (id, value) values (1, 0)");
        transactionManager = new SqliteImmediateTransactionManager(dataSource);
    }

    @AfterEach
    void tearDown() {
        dataSource.close();
    }

    @Test
    @DisplayName("读写事务开始后其他连接不能写入，先读后写的事务提交成功")
    void readWriteTransaction_readThenWrite_shouldHoldWriteLockFromStart() throws Exception {
        try (Connection other = openWithoutBusyWait()) {
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                Integer value = jdbcTemplate.queryForObject("select value from counter where id = 1", Integer.class);
                assertThrows(SQLException.class, () -> increment(other));
                jdbcTemplate.update("update counter set value = ? where id = 1", value + 10);
            });
        }

        assertEquals(10, currentValue());
    }

    @Test
    @DisplayName("只读事务不占用写锁")
    void readOnlyTransaction_shouldNotHoldWriteLock() throws Exception {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setReadOnly(true);

        try (Connection other = openWithoutBusyWait()) {
            template.executeWithoutResult(status -> {
                jdbcTemplate.queryForObject("select value from counter where id = 1", Integer.class);
                try {
                    increment(other);
                } catch (SQLException e) {
                    throw new IllegalStateException(e);
                }
            });
        }

        assertEquals(1, currentValue());
    }

    @ParameterizedTest(name = "rollback={0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("事务提交或回滚后，连接归还连接池前不再占用写锁")
    void transactionCompleted_shouldReleaseWriteLockBeforeConnectionReturned(boolean rollback) throws Exception {
        AtomicReference<Exception> otherWriteError = new AtomicReference<>();
        try (Connection other = openWithoutBusyWait()) {
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                jdbcTemplate.update("update counter set value = value + 1 where id = 1");
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {

                    @Override
                    public void afterCompletion(int completionStatus) {
                        try {
                            increment(other);
                        } catch (SQLException e) {
                            otherWriteError.set(e);
                        }
                    }

                });
                if (rollback) {
                    status.setRollbackOnly();
                }
            });
        }

        assertNull(otherWriteError.get());
        assertEquals(rollback ? 1 : 2, currentValue());
    }

    @ParameterizedTest(name = "rollback={0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("事务结束回调中先读后写，其间其他连接提交了写入，写入仍成功")
    void completionCallback_readThenWrite_shouldSucceedAfterOtherCommit(boolean rollback) throws Exception {
        AtomicReference<Exception> callbackError = new AtomicReference<>();
        try (Connection other = openWithoutBusyWait()) {
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {

                    @Override
                    public void afterCompletion(int completionStatus) {
                        try {
                            Integer value = jdbcTemplate.queryForObject("select value from counter where id = 1", Integer.class);
                            increment(other);
                            jdbcTemplate.update("update counter set value = ? where id = 1", value + 10);
                        } catch (Exception e) {
                            callbackError.set(e);
                        }
                    }

                });
                if (rollback) {
                    status.setRollbackOnly();
                }
            });
        }

        assertNull(callbackError.get());
        assertEquals(10, currentValue());
    }

    @Test
    @DisplayName("等待写锁超时时事务开始失败，同一连接之后仍可开始事务")
    void beginImmediateTimeout_shouldFailAndKeepConnectionUsable() throws Exception {
        SQLiteConnection pooledConnection;
        try (Connection connection = dataSource.getConnection()) {
            pooledConnection = connection.unwrap(SQLiteConnection.class);
        }
        TransactionTemplate template = new TransactionTemplate(transactionManager);

        try (Connection other = openWithoutBusyWait(); Statement statement = other.createStatement()) {
            statement.execute("BEGIN IMMEDIATE");
            assertThrows(CannotCreateTransactionException.class, () -> template.executeWithoutResult(status -> { }));
            statement.execute("ROLLBACK");
        }
        template.executeWithoutResult(status -> jdbcTemplate.update("update counter set value = value + 1 where id = 1"));

        assertEquals(1, currentValue());
        try (Connection connection = dataSource.getConnection()) {
            assertSame(pooledConnection, connection.unwrap(SQLiteConnection.class));
        }
    }

    @Test
    @DisplayName("非 SQLite 连接不执行额外语句")
    void nonSqliteConnection_shouldNotExecuteStatements() throws Exception {
        DataSource otherDataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        when(otherDataSource.getConnection()).thenReturn(connection);

        new TransactionTemplate(new SqliteImmediateTransactionManager(otherDataSource)).executeWithoutResult(status -> { });

        verify(connection, never()).createStatement();
    }

    private Connection openWithoutBusyWait() throws SQLException {
        Properties properties = new Properties();
        properties.setProperty("busy_timeout", "0");
        return DriverManager.getConnection(jdbcUrl, properties);
    }

    private void increment(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("update counter set value = value + 1 where id = 1");
        }
    }

    private int currentValue() {
        return jdbcTemplate.queryForObject("select value from counter where id = 1", Integer.class);
    }

}