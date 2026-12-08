package im.zhaojun.zfile.core.config.mybatis;

import im.zhaojun.zfile.core.config.datasource.DatabaseType;
import org.apache.ibatis.mapping.DatabaseIdProvider;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.SQLException;

/**
 * 识别数据库类型，供 MyBatis 选择对应 SQL；不属于支持的数据库时 databaseId 为空字符串。
 *
 * @author zhaojun
 */
@Component
public class MyDatabaseIdProvider implements DatabaseIdProvider {

    @Override
    public String getDatabaseId(DataSource dataSource) throws SQLException {
        return DatabaseType.fromDataSource(dataSource).map(DatabaseType::getId).orElse("");
    }

}