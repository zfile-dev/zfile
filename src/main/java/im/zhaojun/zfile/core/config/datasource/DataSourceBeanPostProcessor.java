package im.zhaojun.zfile.core.config.datasource;


import cn.hutool.core.io.FileUtil;
import cn.hutool.extra.spring.SpringUtil;
import com.zaxxer.hikari.HikariDataSource;
import im.zhaojun.zfile.core.cli.VersionCli;
import im.zhaojun.zfile.core.util.StringUtils;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.flyway.autoconfigure.FlywayProperties;
import org.springframework.core.PriorityOrdered;
import org.springframework.stereotype.Component;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * 初始化数据源并按数据库类型配置 Flyway 迁移目录；SQLite 启动前创建数据目录，版本更新时备份数据库；MySQL 迁移会话使用 InnoDB。
 *
 * @author zhaojun
 */
@Slf4j
@Component
public class DataSourceBeanPostProcessor implements BeanPostProcessor, PriorityOrdered {

    private static final String DATASOURCE_URL_PROPERTY = "spring.datasource.url";

    private static final String DATA_SOURCE_BEAN_NAME = "dataSource";

    /**
     * HikariCP 的 maximumPoolSize 默认值，等于该值时视为用户未配置连接池大小。
     */
    private static final int HIKARI_DEFAULT_MAX_POOL_SIZE = 10;

    static final String MYSQL_FLYWAY_INIT_SQL = "SET SESSION default_storage_engine=InnoDB;";

    @Override
    public Object postProcessBeforeInitialization(@NonNull Object bean, @NonNull String beanName) throws BeansException {
        if (bean instanceof HikariDataSource dataSource && DATA_SOURCE_BEAN_NAME.equals(beanName)) {
            DatabaseType.fromJdbcUrl(dataSource.getJdbcUrl()).ifPresent(databaseType -> {
                switch (databaseType) {
                    case SQLITE -> processSqliteDataSource(dataSource);
                    case MYSQL -> processMysqlDataSource(dataSource);
                    case POSTGRESQL -> processPostgresqlDataSource(dataSource);
                }
            });
        } else if (bean instanceof FlywayProperties flywayProperties) {
            configureFlyway(flywayProperties, SpringUtil.getProperty(DATASOURCE_URL_PROPERTY));
        }
        return bean;
    }

    /**
     * 初始化 SQLite 数据目录、版本备份、连接池和 PRAGMA 配置。
     *
     * @param   dataSource
     *          数据源
     */
    private void processSqliteDataSource(HikariDataSource dataSource) {
        String jdbcUrl = dataSource.getJdbcUrl();
        String path = jdbcUrl.trim().substring(DatabaseType.SQLITE.getJdbcUrlPrefix().length());
        if (":memory:".equals(path)) {
            log.info("检测到 SQLite 内存数据库（:memory:）, 已跳过目录创建与备份逻辑.");
            applySqliteOptimization(dataSource);
            return;
        }

        File dbFile = new File(path);
        File parentFile = dbFile.getAbsoluteFile().getParentFile();
        String folderPath = (parentFile == null)
                ? FileUtil.getAbsolutePath(new File("."))
                : FileUtil.getAbsolutePath(parentFile);
        log.info("SQLite 数据库文件所在目录: [{}]", folderPath);
        File file = new File(folderPath);
        if (!file.exists()) {
            log.info("检测到 SQLite 数据库文件所在目录不存在, 已自动创建.");
            if (!file.mkdirs()) {
                log.error("SQLite 数据库文件创建失败.");
            }
        } else {
            log.info("检测到 SQLite 数据库文件所在目录已存在, 无需自动创建.");

            // 更新版本时, 先自动备份数据库文件
            String version = VersionCli.currentVersion();
            if (StringUtils.isNotEmpty(version) && !"unknown".equals(version)) {
                String backupPath = folderPath + "/zfile-update-" + version + "-backup.db";
                String absolutePath = dbFile.getAbsolutePath();
                if (!FileUtil.exist(absolutePath)) {
                    log.info("检测到 SQLite 数据库文件不存在, 一般为初始化状态，无需备份.");
                } else if (FileUtil.exist(backupPath)) {
                    log.info("检测到 SQLite 数据库备份文件 [{}] 已存在, 无需再次备份.", backupPath);
                } else {
                    // WAL 模式下，先执行 checkpoint 将日志刷入主文件，确保备份完整
                    walCheckpoint(jdbcUrl);
                    FileUtil.copy(absolutePath, backupPath, false);
                    log.info("自动备份 SQLite 数据库文件到: [{}]", backupPath);
                }
            } else {
                log.warn("无法读取当前构建版本，已跳过 SQLite 数据库版本备份.");
            }
        }

        // 应用 SQLite 连接池优化配置（仅当用户未显式配置时）
        applySqliteOptimization(dataSource);
    }

    /**
     * 应用 SQLite 连接池优化配置.
     * <p>SQLite 为单文件数据库，写操作串行化，连接池过大反而增加锁竞争.</p>
     * <p>PRAGMA 通过 sqlite-jdbc 的 Properties 注入.</p>
     *
     * @param   dataSource
     *          数据源
     */
    private void applySqliteOptimization(HikariDataSource dataSource) {
        if (dataSource.getMaximumPoolSize() == HIKARI_DEFAULT_MAX_POOL_SIZE) {
            dataSource.setMaximumPoolSize(3);
            dataSource.setMinimumIdle(1);
        }

        // 通过 sqlite-jdbc Properties 注入 PRAGMA
        Properties props = dataSource.getDataSourceProperties();
        setIfAbsent(props, "journal_mode", "WAL");
        setIfAbsent(props, "busy_timeout", "30000");
        setIfAbsent(props, "synchronous", "NORMAL");
        setIfAbsent(props, "cache_size", "-20000");
        // WAL 文件在大批量写入或长读事务推迟检查点后保持最大尺寸，检查点后截回 64 MiB，磁盘空间不必等到启动时的 TRUNCATE 检查点才回收
        setIfAbsent(props, "journal_size_limit", "67108864");

        log.info("SQLite 优化配置已应用: maximumPoolSize={}, minimumIdle={}, journal_mode={}, busy_timeout={}, synchronous={}, cache_size={}, journal_size_limit={}",
                dataSource.getMaximumPoolSize(), dataSource.getMinimumIdle(),
                props.getProperty("journal_mode"), props.getProperty("busy_timeout"),
                props.getProperty("synchronous"), props.getProperty("cache_size"),
                props.getProperty("journal_size_limit"));
    }

    /**
     * MySQL 数据源处理：自动应用连接池和驱动优化参数.
     *
     * @param   dataSource
     *          数据源
     */
    private void processMysqlDataSource(HikariDataSource dataSource) {
        if (dataSource.getMaximumPoolSize() == HIKARI_DEFAULT_MAX_POOL_SIZE) {
            dataSource.setMinimumIdle(2);
        }

        // 应用 MySQL Connector/J 驱动优化属性（仅当用户未配置时）
        Properties props = dataSource.getDataSourceProperties();
        setIfAbsent(props, "cachePrepStmts", "true");
        setIfAbsent(props, "prepStmtCacheSize", "250");
        setIfAbsent(props, "prepStmtCacheSqlLimit", "2048");
        setIfAbsent(props, "useServerPrepStmts", "true");
        setIfAbsent(props, "rewriteBatchedStatements", "true");
        setIfAbsent(props, "cacheServerConfiguration", "true");
        setIfAbsent(props, "useLocalSessionState", "true");
        setIfAbsent(props, "elideSetAutoCommits", "true");
        setIfAbsent(props, "maintainTimeStats", "false");

        log.info("MySQL 优化配置已应用: maximumPoolSize={}, minimumIdle={}, prepStmtCache=true",
                dataSource.getMaximumPoolSize(), dataSource.getMinimumIdle());
    }

    /**
     * PostgreSQL 数据源处理：自动应用连接池优化参数.
     *
     * @param   dataSource
     *          数据源
     */
    private void processPostgresqlDataSource(HikariDataSource dataSource) {
        if (dataSource.getMaximumPoolSize() == HIKARI_DEFAULT_MAX_POOL_SIZE) {
            dataSource.setMinimumIdle(2);
        }
        Properties props = dataSource.getDataSourceProperties();
        setIfAbsent(props, "stringtype", "unspecified");
        log.info("PostgreSQL 优化配置已应用: maximumPoolSize={}, minimumIdle={}, stringtype={}",
                dataSource.getMaximumPoolSize(), dataSource.getMinimumIdle(), props.getProperty("stringtype"));
    }

    private void setIfAbsent(Properties props, String key, String value) {
        if (!props.containsKey(key)) {
            props.setProperty(key, value);
        }
    }

    /**
     * 执行 SQLite WAL checkpoint，将 WAL 日志内容刷入主数据库文件.
     * <p>用于备份前确保数据完整性，备份后只需复制主文件即可.</p>
     *
     * @param   jdbcUrl
     *          JDBC 连接 URL
     */
    private void walCheckpoint(String jdbcUrl) {
        try (Connection conn = DriverManager.getConnection(jdbcUrl);
             Statement stmt = conn.createStatement()) {
            stmt.execute("PRAGMA wal_checkpoint(TRUNCATE)");
            log.info("SQLite WAL checkpoint 已执行，日志已刷入主文件.");
        } catch (Exception e) {
            log.warn("SQLite WAL checkpoint 执行失败，备份可能不完整: {}", e.getMessage());
        }
    }

    /**
     * 根据数据库类型配置 Flyway 迁移目录及连接初始化语句.
     * <p>MySQL 迁移会话显式使用 InnoDB，避免实例默认引擎影响建表结果.</p>
     *
     * @param   flywayProperties
     *          Flyway 配置项
     * @param   jdbcUrl
     *          数据源 JDBC URL
     */
    void configureFlyway(FlywayProperties flywayProperties, String jdbcUrl) {
        DatabaseType databaseType = DatabaseType.fromJdbcUrl(jdbcUrl).orElse(null);
        if (databaseType == null) {
            return;
        }
        flywayProperties.setLocations(List.of("classpath:db/migration-" + databaseType.getId()));
        if (databaseType == DatabaseType.MYSQL) {
            List<String> initSqls = new ArrayList<>(flywayProperties.getInitSqls());
            if (!initSqls.contains(MYSQL_FLYWAY_INIT_SQL)) {
                initSqls.add(MYSQL_FLYWAY_INIT_SQL);
                flywayProperties.setInitSqls(initSqls);
            }
        }
    }

    @Override
    public int getOrder() {
        return Integer.MIN_VALUE;
    }

}