package im.zhaojun.zfile.testutil;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;

public final class DisposableDatabaseGuard {

    private DisposableDatabaseGuard() {
    }

    public static void requireEmptySchema(String jdbcUrl, String username, String password) throws SQLException {
        if (!Boolean.getBoolean("zfile.test.disposable-database")) {
            throw new IllegalStateException("外部数据库测试仅允许使用一次性空库；确认后设置 -Dzfile.test.disposable-database=true");
        }
        try (Connection connection = DriverManager.getConnection(jdbcUrl, username, password)) {
            assertEmptySchema(connection);
        }
    }

    static void assertEmptySchema(Connection connection) throws SQLException {
        DatabaseMetaData metadata = connection.getMetaData();
        String catalog;
        String schema;
        switch (metadata.getDatabaseProductName()) {
            case "MySQL" -> {
                catalog = connection.getCatalog();
                schema = null;
                if (catalog == null || catalog.isBlank()) {
                    throw new IllegalStateException("无法确定 MySQL 目标数据库，拒绝执行迁移测试");
                }
            }
            case "PostgreSQL" -> {
                catalog = connection.getCatalog();
                schema = connection.getSchema();
                if (schema == null || schema.isBlank()) {
                    throw new IllegalStateException("无法确定 PostgreSQL 目标 schema，拒绝执行迁移测试");
                }
            }
            default -> throw new IllegalStateException("外部数据库迁移测试仅支持 MySQL 和 PostgreSQL");
        }
        try (ResultSet objects = metadata.getTables(catalog, schema, "%", new String[]{
                "TABLE", "VIEW", "SEQUENCE", "MATERIALIZED VIEW"})) {
            if (objects.next()) {
                throw new IllegalStateException("外部数据库目标 schema 非空（发现 " + objects.getString("TABLE_NAME")
                        + "），拒绝执行迁移测试；请使用全新的一次性空库");
            }
        }
    }

}