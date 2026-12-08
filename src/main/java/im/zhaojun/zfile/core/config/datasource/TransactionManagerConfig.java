package im.zhaojun.zfile.core.config.datasource;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.transaction.autoconfigure.TransactionManagerCustomizers;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.support.JdbcTransactionManager;

import javax.sql.DataSource;

/**
 * 以 {@link SqliteImmediateTransactionManager} 代替 Spring Boot 自动配置的事务管理器.
 *
 * <p>数据库类型在运行时按连接判断，Native Image 构建时固定的条件不影响切换到其他数据库.
 *
 * @author zhaojun
 */
@Configuration(proxyBeanMethods = false)
public class TransactionManagerConfig {

    /**
     * 创建事务管理器，并与 Spring Boot 一样应用 {@code spring.transaction.*} 等事务管理器定制.
     *
     * @param   dataSource
     *          数据源
     * @param   customizers
     *          事务管理器定制
     * @return  事务管理器
     */
    @Bean
    public JdbcTransactionManager transactionManager(DataSource dataSource,
                                                     ObjectProvider<TransactionManagerCustomizers> customizers) {
        SqliteImmediateTransactionManager transactionManager = new SqliteImmediateTransactionManager(dataSource);
        customizers.ifAvailable(customizer -> customizer.customize(transactionManager));
        return transactionManager;
    }

}