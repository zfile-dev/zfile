package im.zhaojun.zfile.module.system.service;

import cn.hutool.core.io.unit.DataSizeUtil;
import im.zhaojun.zfile.core.config.datasource.DatabaseType;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.system.model.result.DbVacuumResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Statement;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 执行 SQLite 数据库空间回收；VACUUM 必须在事务外执行。
 *
 * @author zhaojun
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DbMaintenanceService {

    private static final String SQLITE_MEMORY_PATH = ":memory:";

    private final DataSource dataSource;

    /**
     * VACUUM 并发守卫：同一时刻只允许一个 VACUUM 执行，第二个并发请求直接拒绝（不排队）.
     */
    private final AtomicBoolean vacuuming = new AtomicBoolean(false);

    /**
     * 执行 SQLite VACUUM；非 SQLite 数据库或已有压缩任务运行时拒绝执行。
     *
     * @return  VACUUM 压缩结果，含前后文件大小、回收空间与耗时
     */
    public DbVacuumResult vacuumSqlite() {
        if (!vacuuming.compareAndSet(false, true)) {
            throw new BizException(ErrorCode.BIZ_CONFLICT, "数据库压缩正在执行中，请稍后再试");
        }
        try {
            String jdbcUrl = resolveJdbcUrl();
            if (DatabaseType.fromJdbcUrl(jdbcUrl).orElse(null) != DatabaseType.SQLITE) {
                // 消息中带上实际数据库类型，便于前端直接提示用户
                throw new BizException(ErrorCode.BIZ_UNSUPPORTED_OPERATION,
                        "数据库压缩(VACUUM)仅支持 SQLite，当前数据库为: " + getDatabaseProductNameForDisplay());
            }

            Path dbFile = resolveSqliteDbFile(jdbcUrl);
            long beforeBytes = sizeOf(dbFile);

            log.info("SQLite VACUUM 开始, beforeBytes={}", beforeBytes);
            long start = System.currentTimeMillis();
            // WAL 模式下先 checkpoint(TRUNCATE) 将日志刷入主文件，再 VACUUM 才能真正回收空间
            executeMaintenance("PRAGMA wal_checkpoint(TRUNCATE)");
            executeMaintenance("VACUUM");
            long durationMs = System.currentTimeMillis() - start;

            long afterBytes = sizeOf(dbFile);
            long reclaimedBytes = Math.max(0L, beforeBytes - afterBytes);

            DbVacuumResult result = new DbVacuumResult();
            result.setBeforeBytes(beforeBytes);
            result.setAfterBytes(afterBytes);
            result.setReclaimedBytes(reclaimedBytes);
            result.setReclaimedReadable(DataSizeUtil.format(reclaimedBytes));
            result.setDurationMs(durationMs);

            log.info("SQLite VACUUM 完成, durationMs={}, reclaimedBytes={}, afterBytes={}",
                    durationMs, reclaimedBytes, afterBytes);
            return result;
        } finally {
            vacuuming.set(false);
        }
    }

    private String resolveJdbcUrl() {
        try (Connection conn = dataSource.getConnection()) {
            return conn.getMetaData().getURL();
        } catch (Exception e) {
            log.warn("获取数据库类型失败: {}", e.getMessage());
            throw new BizException(ErrorCode.BIZ_ADMIN_ERROR, "获取数据库类型失败: " + e.getMessage(), e);
        }
    }

    /**
     * 读取数据库产品名供展示；失败返回 null，避免阻断运行环境查询。
     *
     * @return  数据库产品名称；获取失败时返回 {@code null}
     */
    public String getDatabaseProductNameForDisplay() {
        try (Connection conn = dataSource.getConnection()) {
            return conn.getMetaData().getDatabaseProductName();
        } catch (Exception e) {
            log.warn("获取数据库类型失败(展示用): {}", e.getMessage());
            return null;
        }
    }

    /**
     * 在事务外通过原生连接执行一条维护语句（VACUUM / PRAGMA）.
     *
     * @param   sql
     *          要执行的维护语句
     */
    private void executeMaintenance(String sql) {
        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute(sql);
        } catch (Exception e) {
            log.warn("SQLite 维护语句执行失败, sql={}, error={}", sql, e.getMessage());
            throw new BizException(ErrorCode.BIZ_ADMIN_ERROR, "数据库压缩(VACUUM)执行失败: " + e.getMessage(), e);
        }
    }

    /**
     * 从 JDBC URL 解析 SQLite 数据库文件路径.
     *
     * <p>内存库（{@code :memory:}）返回 null（调用方按 0 字节处理）。
     *
     * @param   jdbcUrl
     *          SQLite JDBC URL
     * @return  SQLite 数据库文件路径；内存库或路径为空时返回 null
     */
    private Path resolveSqliteDbFile(String jdbcUrl) {
        String path = jdbcUrl.trim().substring(DatabaseType.SQLITE.getJdbcUrlPrefix().length());
        if (path.isEmpty() || SQLITE_MEMORY_PATH.equals(path)) {
            return null;
        }
        return new File(path).toPath();
    }

    /**
     * 读取数据库文件大小（字节），文件不存在 / 路径为 null 时返回 0.
     *
     * @param   dbFile
     *          数据库文件路径
     * @return  文件字节数，无法读取时返回 0
     */
    private long sizeOf(Path dbFile) {
        if (dbFile == null) {
            return 0L;
        }
        try {
            if (!Files.isRegularFile(dbFile)) {
                return 0L;
            }
            return Files.size(dbFile);
        } catch (Exception e) {
            log.warn("读取数据库文件大小失败: {}", e.getMessage());
            return 0L;
        }
    }

}