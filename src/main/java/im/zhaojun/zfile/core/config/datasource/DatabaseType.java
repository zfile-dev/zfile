package im.zhaojun.zfile.core.config.datasource;

import com.baomidou.mybatisplus.annotation.DbType;
import lombok.Getter;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * 支持的数据库类型，统一按 JDBC URL 前缀识别。
 *
 * <p>新增数据库类型时在此增加常量，提供 {@code db/migration-{id}} 迁移目录和 Mapper 中 databaseId 为 id 的 SQL，
 * 并在 {@link DataSourceBeanPostProcessor} 中补充连接池参数处理。
 *
 * @author zhaojun
 */
@Getter
public enum DatabaseType {

    SQLITE("jdbc:sqlite:", "sqlite", DbType.SQLITE),

    // 前缀不带冒号，以同时匹配 jdbc:mysql+srv: 等 Connector/J 的 URL 变体。
    MYSQL("jdbc:mysql", "mysql", DbType.MYSQL),
    POSTGRESQL("jdbc:postgresql:", "postgresql", DbType.POSTGRE_SQL);

    private final String jdbcUrlPrefix;

    /**
     * MyBatis databaseId，也是 Flyway 迁移目录 {@code db/migration-{id}} 的后缀.
     */
    private final String id;

    /**
     * MyBatis-Plus 分页插件使用的方言.
     */
    private final DbType dbType;

    DatabaseType(String jdbcUrlPrefix, String id, DbType dbType) {
        this.jdbcUrlPrefix = jdbcUrlPrefix;
        this.id = id;
        this.dbType = dbType;
    }

    /**
     * 按 JDBC URL 前缀识别数据库类型，忽略大小写和首尾空白.
     *
     * @param   jdbcUrl
     *          JDBC URL
     * @return  数据库类型；URL 为空或不属于支持的数据库时为空
     */
    public static Optional<DatabaseType> fromJdbcUrl(String jdbcUrl) {
        if (jdbcUrl == null) {
            return Optional.empty();
        }
        String normalized = jdbcUrl.trim().toLowerCase(Locale.ROOT);
        return Arrays.stream(values())
                .filter(type -> normalized.startsWith(type.jdbcUrlPrefix))
                .findFirst();
    }

    /**
     * 按数据源连接的 JDBC URL 识别数据库类型.
     *
     * @param   dataSource
     *          数据源
     * @return  数据库类型；不属于支持的数据库时为空
     * @throws  SQLException
     *          获取连接或连接元数据失败
     */
    public static Optional<DatabaseType> fromDataSource(DataSource dataSource) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            return fromJdbcUrl(connection.getMetaData().getURL());
        }
    }

}