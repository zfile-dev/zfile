package im.zhaojun.zfile.core.config.datasource;

import org.springframework.jdbc.datasource.ConnectionHolder;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.sqlite.SQLiteConnection;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * SQLite 的读写事务在开始时即获取写锁.
 *
 * <p>sqlite-jdbc 默认以 BEGIN DEFERRED 开始事务，第一次写入时才申请写锁。WAL 模式下，事务读取后若其他连接已提交写入，
 * 此时申请写锁会立即失败（SQLITE_BUSY_SNAPSHOT），busy_timeout 不会等待，先读后写的事务因此偶发失败。读写事务改为在开始时
 * 以 BEGIN IMMEDIATE 获取写锁，等待时间受 busy_timeout 约束；只读事务和其他数据库的连接不受影响。
 *
 * <p>未使用连接属性 transaction_mode：sqlite-jdbc 在每次提交和回滚后立即以该模式开始下一个事务，设为 IMMEDIATE 时连接在
 * 归还连接池前会再次占用写锁，提交也可能因等待写锁超时而报错，但数据已经提交。这里只替换 Spring 开始的事务.
 *
 * <p>提交和回滚后立即恢复自动提交。事务结束回调（afterCommit、afterCompletion 及提交后事件监听）在连接归还连接池前
 * 使用同一连接执行，sqlite-jdbc 提交和回滚后又开始了延迟事务，回调中的写入要到连接归还时才提交，期间一直持有写锁，
 * 先读后写也会遇到 SQLITE_BUSY_SNAPSHOT；恢复自动提交后回调中的每条语句单独提交.
 *
 * <p>写锁在整个事务期间持有，事务内不应执行密码哈希、网络请求等耗时操作，也不能等待其他连接写入：
 * 例如 REQUIRES_NEW 开始的新事务会一直等待当前事务的写锁，直到 busy_timeout 超时失败.
 *
 * @author zhaojun
 */
public class SqliteImmediateTransactionManager extends JdbcTransactionManager {

    public SqliteImmediateTransactionManager(DataSource dataSource) {
        super(dataSource);
    }

    @Override
    protected void prepareTransactionalConnection(Connection con, TransactionDefinition definition) throws SQLException {
        super.prepareTransactionalConnection(con, definition);
        if (definition.isReadOnly() || !con.isWrapperFor(SQLiteConnection.class)) {
            return;
        }
        try (Statement statement = con.createStatement()) {
            // 关闭自动提交时 sqlite-jdbc 已开始延迟事务，此时尚未读写，回滚后重新以立即模式开始。
            statement.execute("ROLLBACK");
            try {
                statement.execute("BEGIN IMMEDIATE");
            } catch (SQLException e) {
                // 等待写锁超时后恢复驱动开始的延迟事务，连接归还连接池、恢复自动提交时提交该空事务才不会出错。
                statement.execute("BEGIN");
                throw e;
            }
        }
    }

    @Override
    protected void doCommit(DefaultTransactionStatus status) {
        super.doCommit(status);
        restoreAutoCommit();
    }

    @Override
    protected void doRollback(DefaultTransactionStatus status) {
        super.doRollback(status);
        restoreAutoCommit();
    }

    private void restoreAutoCommit() {
        ConnectionHolder holder = (ConnectionHolder) TransactionSynchronizationManager.getResource(obtainDataSource());
        Connection con = holder.getConnection();
        try {
            if (con.isWrapperFor(SQLiteConnection.class)) {
                con.setAutoCommit(true);
            }
        } catch (SQLException e) {
            // 事务已提交或回滚，不能再报告为事务失败；连接归还连接池前 Spring 会再次恢复自动提交并处理失败。
            logger.warn("Could not restore JDBC Connection auto-commit after transaction completion", e);
        }
    }

}