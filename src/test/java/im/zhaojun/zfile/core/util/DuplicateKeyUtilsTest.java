package im.zhaojun.zfile.core.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.UncategorizedSQLException;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("唯一键冲突判定工具测试")
class DuplicateKeyUtilsTest {

    static Stream<Arguments> shapes() {
        return Stream.of(
                Arguments.of("null", null, false),
                Arguments.of("DuplicateKeyException", new DuplicateKeyException("uk"), true),
                Arguments.of("嵌套在 RuntimeException 中的 DuplicateKeyException",
                        new RuntimeException("outer", new IllegalStateException("mid", new DuplicateKeyException("uk"))), true),
                Arguments.of("SQLite 扩展码 UNIQUE",
                        new UncategorizedSQLException("insert", "sql", new SQLException("x", null, 2067)), true),
                Arguments.of("SQLite 扩展码 PRIMARYKEY",
                        new UncategorizedSQLException("insert", "sql", new SQLException("x", null, 1555)), true),
                Arguments.of("基础码 19 且文案为 UNIQUE",
                        new UncategorizedSQLException("insert", "sql",
                                new SQLException("[SQLITE_CONSTRAINT] UNIQUE constraint failed: t.c", null, 19)), true),
                Arguments.of("基础码 19 且文案为 PRIMARY KEY",
                        new UncategorizedSQLException("insert", "sql",
                                new SQLException("PRIMARY KEY constraint failed: t.id", null, 19)), true),
                Arguments.of("SQLException 经 getNextException 之外的 cause 链嵌套",
                        new RuntimeException(new RuntimeException(new SQLException("x", null, 2067))), true),
                Arguments.of("NOT NULL",
                        new UncategorizedSQLException("insert", "sql",
                                new SQLException("[SQLITE_CONSTRAINT_NOTNULL] NOT NULL constraint failed: t.c", null, 1299)), false),
                Arguments.of("FOREIGN KEY",
                        new UncategorizedSQLException("insert", "sql",
                                new SQLException("[SQLITE_CONSTRAINT_FOREIGNKEY] FOREIGN KEY constraint failed", null, 787)), false),
                Arguments.of("CHECK",
                        new UncategorizedSQLException("insert", "sql",
                                new SQLException("[SQLITE_CONSTRAINT_CHECK] CHECK constraint failed: c", null, 275)), false),
                Arguments.of("非 Duplicate 的 DataIntegrityViolationException",
                        new DataIntegrityViolationException("not null"), false),
                Arguments.of("无关异常", new IllegalStateException("boom"), false),
                Arguments.of("消息为 null 的 SQLException", new SQLException((String) null), false)
        );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("shapes")
    @DisplayName("按异常形态判定是否为唯一键冲突")
    void isDuplicateKey_byShape(String name, Throwable throwable, boolean expected) {
        assertEquals(expected, DuplicateKeyUtils.isDuplicateKey(throwable));
    }

    @Test
    @DisplayName("循环引用的异常链不会死循环")
    void isDuplicateKey_cyclicCause_terminates() {
        RuntimeException a = new RuntimeException("a");
        RuntimeException b = new RuntimeException("b", a);
        a.initCause(b);

        assertFalse(DuplicateKeyUtils.isDuplicateKey(a));
    }

    @Test
    @DisplayName("真实 SQLite 驱动抛出的约束失败按类型区分")
    void isDuplicateKey_realSqliteDriver() throws Exception {
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:");
             Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
            statement.execute("CREATE TABLE parent (id INTEGER PRIMARY KEY)");
            statement.execute("CREATE TABLE child (id INTEGER PRIMARY KEY, code TEXT UNIQUE, "
                    + "name TEXT NOT NULL DEFAULT \"n\", parent_id INTEGER REFERENCES parent(id), "
                    + "age INTEGER CHECK (age >= 0))");
            statement.execute("INSERT INTO parent (id) VALUES (1)");
            statement.execute("INSERT INTO child (id, code) VALUES (1, \"c1\")");

            SQLException uniqueViolation = assertThrows(SQLException.class,
                    () -> statement.execute("INSERT INTO child (id, code) VALUES (2, \"c1\")"));
            SQLException primaryKeyViolation = assertThrows(SQLException.class,
                    () -> statement.execute("INSERT INTO child (id, code) VALUES (1, \"c2\")"));
            SQLException notNullViolation = assertThrows(SQLException.class,
                    () -> statement.execute("INSERT INTO child (id, code, name) VALUES (3, \"c3\", NULL)"));
            SQLException foreignKeyViolation = assertThrows(SQLException.class,
                    () -> statement.execute("INSERT INTO child (id, code, parent_id) VALUES (4, \"c4\", 99)"));
            SQLException checkViolation = assertThrows(SQLException.class,
                    () -> statement.execute("INSERT INTO child (id, code, age) VALUES (5, \"c5\", -1)"));

            assertTrue(DuplicateKeyUtils.isDuplicateKey(uniqueViolation));
            assertTrue(DuplicateKeyUtils.isDuplicateKey(primaryKeyViolation));
            assertFalse(DuplicateKeyUtils.isDuplicateKey(notNullViolation));
            assertFalse(DuplicateKeyUtils.isDuplicateKey(foreignKeyViolation));
            assertFalse(DuplicateKeyUtils.isDuplicateKey(checkViolation));
        }
    }

}