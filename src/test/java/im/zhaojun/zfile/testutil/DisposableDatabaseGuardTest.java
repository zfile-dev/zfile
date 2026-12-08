package im.zhaojun.zfile.testutil;

import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DisposableDatabaseGuardTest {

    @Test
    void assertEmptySchema_onlyAllowsEmptyDatabase() throws Exception {
        Connection connection = mock(Connection.class);
        DatabaseMetaData metadata = mock(DatabaseMetaData.class);
        ResultSet objects = mock(ResultSet.class);
        when(connection.getCatalog()).thenReturn("test_database");
        when(connection.getSchema()).thenReturn("public");
        when(connection.getMetaData()).thenReturn(metadata);
        when(metadata.getDatabaseProductName()).thenReturn("PostgreSQL");
        when(metadata.getTables(eq("test_database"), eq("public"), eq("%"), any())).thenReturn(objects);
        when(objects.next()).thenReturn(false, true);
        when(objects.getString("TABLE_NAME")).thenReturn("existing_data");

        assertDoesNotThrow(() -> DisposableDatabaseGuard.assertEmptySchema(connection));
        assertThrows(IllegalStateException.class, () -> DisposableDatabaseGuard.assertEmptySchema(connection));
    }

    @Test
    void assertEmptySchema_mysqlChecksOnlySelectedDatabase() throws Exception {
        Connection connection = mock(Connection.class);
        DatabaseMetaData metadata = mock(DatabaseMetaData.class);
        ResultSet objects = mock(ResultSet.class);
        when(connection.getCatalog()).thenReturn("test_database");
        when(connection.getMetaData()).thenReturn(metadata);
        when(metadata.getDatabaseProductName()).thenReturn("MySQL");
        when(metadata.getTables(eq("test_database"), isNull(), eq("%"), any())).thenReturn(objects);
        when(objects.next()).thenReturn(true);
        when(objects.getString("TABLE_NAME")).thenReturn("business_data");

        assertThrows(IllegalStateException.class, () -> DisposableDatabaseGuard.assertEmptySchema(connection));
    }

}