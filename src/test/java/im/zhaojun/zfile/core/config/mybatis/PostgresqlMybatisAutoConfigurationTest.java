package im.zhaojun.zfile.core.config.mybatis;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("PostgreSQL MyBatis 自动配置")
class PostgresqlMybatisAutoConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    PostgresqlMybatisAutoConfiguration.class,
                    DataSourceAutoConfiguration.class))
            .withPropertyValues(
                    "spring.datasource.driver-class-name=org.sqlite.JDBC",
                    "spring.datasource.url=jdbc:sqlite::memory:");

    @Test
    @DisplayName("数据源自动配置完成后注册标识符兼容拦截器")
    void postgresqlIdentifierQuoteInterceptor_dataSourceAvailable() {
        contextRunner.run(context -> assertThat(context)
                .hasSingleBean(PostgresqlIdentifierQuoteInterceptor.class));
    }

}