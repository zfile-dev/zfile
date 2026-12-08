package im.zhaojun.zfile.core.config.datasource;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration;
import org.springframework.boot.transaction.autoconfigure.TransactionManagerCustomizationAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;

import javax.sql.DataSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.Mockito.mock;

/**
 * {@link TransactionManagerConfig} 测试.
 *
 * @author zhaojun
 */
@DisplayName("事务管理器配置")
class TransactionManagerConfigTest {

    @Test
    @DisplayName("代替自动配置的事务管理器，并应用 spring.transaction 配置")
    void transactionManager_shouldReplaceAutoConfiguredManagerAndApplyCustomizers() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(DataSourceTransactionManagerAutoConfiguration.class,
                        TransactionManagerCustomizationAutoConfiguration.class))
                .withUserConfiguration(TransactionManagerConfig.class)
                .withBean(DataSource.class, () -> mock(DataSource.class))
                .withPropertyValues("spring.transaction.default-timeout=7s")
                .run(context -> {
                    PlatformTransactionManager transactionManager = context.getBean(PlatformTransactionManager.class);

                    assertInstanceOf(SqliteImmediateTransactionManager.class, transactionManager);
                    assertEquals(7, ((AbstractPlatformTransactionManager) transactionManager).getDefaultTimeout());
                });
    }

}