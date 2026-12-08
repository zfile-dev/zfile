package im.zhaojun.zfile.core.config.datasource;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("数据库类型识别")
class DatabaseTypeTest {

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "jdbc:sqlite:/data/zfile.db | SQLITE",
            "jdbc:mysql://db.internal/zfile | MYSQL",
            "jdbc:mysql+srv://cluster/zfile | MYSQL",
            "jdbc:postgresql://db/zfile | POSTGRESQL",
            "'  JDBC:PostgreSQL://h/db ' | POSTGRESQL"
    })
    @DisplayName("按 JDBC URL 前缀识别，忽略大小写和首尾空白")
    void fromJdbcUrl_supportedUrl(String jdbcUrl, DatabaseType expected) {
        assertEquals(Optional.of(expected), DatabaseType.fromJdbcUrl(jdbcUrl));
    }

    @ParameterizedTest(name = "[{0}]")
    @NullSource
    @ValueSource(strings = {"", "   ", "jdbc:h2:mem:zfile", "sqlite:/data/zfile.db"})
    @DisplayName("URL 为空或不属于支持的数据库时为空")
    void fromJdbcUrl_unsupportedUrl(String jdbcUrl) {
        assertEquals(Optional.empty(), DatabaseType.fromJdbcUrl(jdbcUrl));
    }

    @Test
    @DisplayName("数据源按连接元数据中的 JDBC URL 识别并关闭连接")
    void fromDataSource_usesConnectionUrl() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getMetaData()).thenReturn(metaData);
        when(metaData.getURL()).thenReturn("jdbc:postgresql://db/zfile");

        assertEquals(Optional.of(DatabaseType.POSTGRESQL), DatabaseType.fromDataSource(dataSource));
        verify(connection).close();
    }

}