package im.zhaojun.zfile.core.config.mybatis;

import com.baomidou.mybatisplus.core.toolkit.PluginUtils;
import im.zhaojun.zfile.core.config.datasource.DatabaseType;
import org.apache.ibatis.executor.statement.StatementHandler;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Signature;

import javax.sql.DataSource;
import java.sql.Connection;

/**
 * 仅在 PostgreSQL 数据源下，将 SQL 标识符的反引号转换为双引号。
 *
 * @author zhaojun
 */
@Intercepts(@Signature(type = StatementHandler.class, method = "prepare",
        args = {Connection.class, Integer.class}))
public class PostgresqlIdentifierQuoteInterceptor implements Interceptor {

    private final boolean postgresql;

    /**
     * 创建 PostgreSQL 标识符引号兼容拦截器.
     *
     * @param   dataSource
     *          当前业务数据源
     */
    public PostgresqlIdentifierQuoteInterceptor(DataSource dataSource) {
        this.postgresql = isPostgresql(dataSource);
    }

    @Override
    public Object intercept(Invocation invocation) throws Throwable {
        if (postgresql) {
            StatementHandler statementHandler = (StatementHandler) invocation.getTarget();
            PluginUtils.MPBoundSql boundSql = PluginUtils.mpBoundSql(statementHandler.getBoundSql());
            String sql = boundSql.sql();
            if (sql != null && sql.indexOf('`') >= 0) {
                boundSql.sql(quoteIdentifiers(sql));
            }
        }
        return invocation.proceed();
    }

    /**
     * 将 MySQL 风格标识符引号转换为 PostgreSQL 双引号.
     *
     * @param   sql
     *          待转换 SQL
     * @return  PostgreSQL 可执行的 SQL
     */
    static String quoteIdentifiers(String sql) {
        return sql.replace('`', '"');
    }

    private boolean isPostgresql(DataSource dataSource) {
        try {
            return DatabaseType.fromDataSource(dataSource).orElse(null) == DatabaseType.POSTGRESQL;
        } catch (Exception e) {
            throw new IllegalStateException("识别数据库类型失败，无法初始化 PostgreSQL 标识符兼容处理", e);
        }
    }

}