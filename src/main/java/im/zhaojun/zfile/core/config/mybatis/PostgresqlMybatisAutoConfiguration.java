package im.zhaojun.zfile.core.config.mybatis;

import org.apache.ibatis.plugin.Interceptor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.context.annotation.Bean;

import javax.sql.DataSource;

@AutoConfiguration(after = DataSourceAutoConfiguration.class)
@ConditionalOnClass(Interceptor.class)
public class PostgresqlMybatisAutoConfiguration {

    /**
     * 创建 PostgreSQL 标识符引号兼容拦截器.
     *
     * @param   dataSource
     *          当前业务数据源
     * @return  PostgreSQL 标识符引号兼容拦截器
     */
    @Bean
    @ConditionalOnBean(DataSource.class)
    @ConditionalOnMissingBean
    public PostgresqlIdentifierQuoteInterceptor postgresqlIdentifierQuoteInterceptor(DataSource dataSource) {
        return new PostgresqlIdentifierQuoteInterceptor(dataSource);
    }

}