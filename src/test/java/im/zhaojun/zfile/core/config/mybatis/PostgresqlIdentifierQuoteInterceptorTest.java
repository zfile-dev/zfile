package im.zhaojun.zfile.core.config.mybatis;

import org.apache.ibatis.builder.StaticSqlSource;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.executor.statement.RoutingStatementHandler;
import org.apache.ibatis.executor.statement.StatementHandler;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.mapping.SqlCommandType;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Plugin;
import org.apache.ibatis.plugin.Signature;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.RowBounds;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("PostgreSQL 标识符引号兼容拦截器")
class PostgresqlIdentifierQuoteInterceptorTest {

    @Nested
    @DisplayName("标识符转换")
    class QuoteIdentifiers {

        @Test
        @DisplayName("反引号转换为双引号")
        void quoteIdentifiers_backtick() {
            String sql = PostgresqlIdentifierQuoteInterceptor.quoteIdentifiers(
                    "select `id`, `key` from `user` where `username` = ?");

            assertEquals("select \"id\", \"key\" from \"user\" where \"username\" = ?", sql);
        }

        @Test
        @DisplayName("无反引号 SQL 保持不变")
        void quoteIdentifiers_withoutBacktick() {
            String sql = "select id from storage_source";

            assertEquals(sql, PostgresqlIdentifierQuoteInterceptor.quoteIdentifiers(sql));
        }

    }

    @Nested
    @DisplayName("SQL 拦截")
    class InterceptSql {

        @Test
        @DisplayName("目标存在 MyBatis 插件代理时仍转换标识符")
        void intercept_pluginProxy() throws Throwable {
            PostgresqlIdentifierQuoteInterceptor interceptor = createPostgresqlInterceptor();
            BoundSql boundSql = createBoundSql("select `id` from `user`");
            StatementHandler statementHandler = createStatementHandler(boundSql);
            StatementHandler proxiedHandler = (StatementHandler) Plugin.wrap(
                    statementHandler, new PassthroughStatementInterceptor());
            Invocation invocation = new Invocation(
                    proxiedHandler, StatementHandler.class.getMethod("getBoundSql"), new Object[0]);

            Object result = interceptor.intercept(invocation);

            assertSame(boundSql, result);
            assertEquals("select \"id\" from \"user\"", boundSql.getSql());
        }

        private PostgresqlIdentifierQuoteInterceptor createPostgresqlInterceptor() throws Exception {
            DataSource dataSource = mock(DataSource.class);
            Connection connection = mock(Connection.class);
            DatabaseMetaData databaseMetaData = mock(DatabaseMetaData.class);
            when(dataSource.getConnection()).thenReturn(connection);
            when(connection.getMetaData()).thenReturn(databaseMetaData);
            when(databaseMetaData.getURL()).thenReturn("jdbc:postgresql://127.0.0.1:5432/zfile");
            return new PostgresqlIdentifierQuoteInterceptor(dataSource);
        }

        private BoundSql createBoundSql(String sql) {
            return new BoundSql(new Configuration(), sql, java.util.List.of(), null);
        }

        private StatementHandler createStatementHandler(BoundSql boundSql) {
            Configuration configuration = new Configuration();
            MappedStatement mappedStatement = new MappedStatement.Builder(
                    configuration,
                    "nativePostgresqlProxyTest",
                    new StaticSqlSource(configuration, boundSql.getSql()),
                    SqlCommandType.SELECT
            ).build();
            return new RoutingStatementHandler(
                    mock(Executor.class), mappedStatement, null, RowBounds.DEFAULT, null, boundSql);
        }

    }

    @Intercepts(@Signature(type = StatementHandler.class, method = "prepare",
            args = {Connection.class, Integer.class}))
    static class PassthroughStatementInterceptor implements Interceptor {

        @Override
        public Object intercept(Invocation invocation) throws Throwable {
            return invocation.proceed();
        }

    }

}