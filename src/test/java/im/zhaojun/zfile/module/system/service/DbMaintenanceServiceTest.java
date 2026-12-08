package im.zhaojun.zfile.module.system.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.system.model.result.DbVacuumResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.sql.DataSource;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 数据库维护服务测试.
 *
 * <p>覆盖非 SQLite 拒绝、并发守卫拒绝，以及对真实 SQLite 文件执行 VACUUM 的端到端结果。
 *
 * @author zhaojun
 */
@DisplayName("DbMaintenanceService 数据库维护服务测试")
class DbMaintenanceServiceTest {

    @Nested
    @DisplayName("数据库类型守卫")
    class DatabaseTypeGuardTest {

        @Test
        @DisplayName("当前数据库为 MySQL → 以不支持的操作拒绝且消息含实际库类型")
        void vacuumSqlite_nonSqliteRejected() throws Exception {
            DataSource dataSource = mock(DataSource.class);
            Connection conn = mock(Connection.class);
            DatabaseMetaData metaData = mock(DatabaseMetaData.class);
            when(dataSource.getConnection()).thenReturn(conn);
            when(conn.getMetaData()).thenReturn(metaData);
            when(metaData.getURL()).thenReturn("jdbc:mysql://127.0.0.1:3306/zfile");
            when(metaData.getDatabaseProductName()).thenReturn("MySQL");

            BizException ex = assertThrows(BizException.class,
                    () -> new DbMaintenanceService(dataSource).vacuumSqlite());
            assertEquals(ErrorCode.BIZ_UNSUPPORTED_OPERATION.getCode(), ex.getCode());
            assertTrue(ex.getMessage().contains("MySQL"),
                    "异常消息应包含实际数据库类型 MySQL，实际为: " + ex.getMessage());
        }

        @Test
        @DisplayName("读取数据库类型失败时拒绝执行并保留原始原因")
        void vacuumSqlite_metadataFailure_keepsCause() throws Exception {
            DataSource dataSource = mock(DataSource.class);
            SQLException cause = new SQLException("connection refused");
            when(dataSource.getConnection()).thenThrow(cause);

            BizException ex = assertThrows(BizException.class,
                    () -> new DbMaintenanceService(dataSource).vacuumSqlite());
            assertEquals(ErrorCode.BIZ_ADMIN_ERROR.getCode(), ex.getCode());
            assertSame(cause, ex.getCause());
        }

    }

    @Nested
    @DisplayName("并发守卫")
    class ConcurrencyGuardTest {

        @Test
        @DisplayName("已有 VACUUM 执行中时第二次调用直接拒绝，前一次结束后可再次执行")
        void vacuumSqlite_concurrentRejected() throws Exception {
            CountDownLatch firstEntered = new CountDownLatch(1);
            CountDownLatch releaseFirst = new CountDownLatch(1);
            SQLException connectionFailure = new SQLException("connection refused");
            DataSource dataSource = mock(DataSource.class);
            when(dataSource.getConnection())
                    .thenAnswer(_ -> {
                        firstEntered.countDown();
                        assertTrue(releaseFirst.await(10, TimeUnit.SECONDS));
                        throw connectionFailure;
                    })
                    .thenThrow(connectionFailure);
            DbMaintenanceService service = new DbMaintenanceService(dataSource);

            try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
                Future<?> first = executor.submit(service::vacuumSqlite);
                assertTrue(firstEntered.await(10, TimeUnit.SECONDS));

                BizException rejected = assertThrows(BizException.class, service::vacuumSqlite);
                assertEquals(ErrorCode.BIZ_CONFLICT.getCode(), rejected.getCode());

                releaseFirst.countDown();
                ExecutionException firstFailure = assertThrows(ExecutionException.class,
                        () -> first.get(10, TimeUnit.SECONDS));
                assertEquals(ErrorCode.BIZ_ADMIN_ERROR.getCode(), ((BizException) firstFailure.getCause()).getCode());
            }

            BizException next = assertThrows(BizException.class, service::vacuumSqlite);
            assertEquals(ErrorCode.BIZ_ADMIN_ERROR.getCode(), next.getCode());
        }

    }

    @Nested
    @DisplayName("真实 SQLite VACUUM")
    class RealSqliteVacuumTest {

        @Test
        @DisplayName("对真实 SQLite 文件执行 VACUUM → 成功完成并测量前后文件大小")
        void vacuumSqlite_realFile(@TempDir Path tempDir) throws Exception {
            Path dbFile = tempDir.resolve("zfile-vacuum-test.db");
            String jdbcUrl = "jdbc:sqlite:" + dbFile.toAbsolutePath();

            // 制造碎片：建表 → 插入大量数据 → 删除大部分 → 文件出现可回收空间
            try (Connection conn = DriverManager.getConnection(jdbcUrl);
                 Statement stmt = conn.createStatement()) {
                stmt.execute("PRAGMA journal_mode=WAL");
                stmt.execute("CREATE TABLE t (id INTEGER PRIMARY KEY, payload TEXT)");
                for (int i = 0; i < 2000; i++) {
                    stmt.execute("INSERT INTO t (payload) VALUES ('"
                            + "x".repeat(200) + "')");
                }
                stmt.execute("DELETE FROM t WHERE id > 100");
            }

            DataSource dataSource = new SingleUrlDataSource(jdbcUrl);
            DbVacuumResult result = new DbMaintenanceService(dataSource).vacuumSqlite();

            assertNotNull(result);
            assertNotNull(result.getBeforeBytes());
            assertNotNull(result.getAfterBytes());
            assertTrue(result.getBeforeBytes() > 0, "VACUUM 前文件大小应被测量到正值");
            assertTrue(result.getAfterBytes() > 0, "VACUUM 后文件大小应被测量到正值");
            assertTrue(result.getReclaimedBytes() > 0, "删除大部分数据后 VACUUM 应回收空间");
            assertEquals(Math.max(0L, result.getBeforeBytes() - result.getAfterBytes()),
                    result.getReclaimedBytes());
            assertNotNull(result.getReclaimedReadable());
            assertTrue(result.getDurationMs() >= 0, "耗时应为非负毫秒数");
        }

    }

    /**
     * 仅按固定 JDBC URL 直连的极简 DataSource，供集成测试使用，避免引入连接池.
     */
    private static final class SingleUrlDataSource implements DataSource {

        private final String jdbcUrl;

        private SingleUrlDataSource(String jdbcUrl) {
            this.jdbcUrl = jdbcUrl;
        }

        @Override
        public Connection getConnection() throws java.sql.SQLException {
            return DriverManager.getConnection(jdbcUrl);
        }

        @Override
        public Connection getConnection(String username, String password) throws java.sql.SQLException {
            return DriverManager.getConnection(jdbcUrl, username, password);
        }

        @Override
        public java.io.PrintWriter getLogWriter() {
            return null;
        }

        @Override
        public void setLogWriter(java.io.PrintWriter out) {
            // no-op
        }

        @Override
        public void setLoginTimeout(int seconds) {
            // no-op
        }

        @Override
        public int getLoginTimeout() {
            return 0;
        }

        @Override
        public java.util.logging.Logger getParentLogger() {
            return java.util.logging.Logger.getGlobal();
        }

        @Override
        public <T> T unwrap(Class<T> iface) {
            return null;
        }

        @Override
        public boolean isWrapperFor(Class<?> iface) {
            return false;
        }

    }

}