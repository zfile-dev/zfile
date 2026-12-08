package im.zhaojun.zfile.core.util;

import org.springframework.dao.DuplicateKeyException;

import java.sql.SQLException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * 唯一键冲突判定工具。
 *
 * @author zhaojun
 */
public class DuplicateKeyUtils {

    /** SQLite 扩展结果码 SQLITE_CONSTRAINT_PRIMARYKEY。 */
    private static final int SQLITE_CONSTRAINT_PRIMARYKEY = 1555;

    /** SQLite 扩展结果码 SQLITE_CONSTRAINT_UNIQUE。 */
    private static final int SQLITE_CONSTRAINT_UNIQUE = 2067;

    private DuplicateKeyUtils() {
    }

    /**
     * 判断异常链中是否包含唯一键或主键冲突。
     * <p>
     * SQLite 的唯一约束冲突不会被 Spring 翻译为 {@link DuplicateKeyException}，而是以
     * UncategorizedSQLException 抛出，原因为 SQLITE_CONSTRAINT 族的 {@link SQLException}。
     * 驱动可能只返回基础码 19，因此除扩展码 1555/2067 外，还按 SQLite 的约束失败文案
     * 或错误名判断；NOT NULL、FOREIGN KEY、CHECK 约束失败不属于唯一键冲突。
     *
     * @param   throwable
     *          待判定异常，可为 null
     * @return  异常链中任一环节为 DuplicateKeyException 或 SQLite 唯一/主键约束失败时返回 true
     */
    public static boolean isDuplicateKey(Throwable throwable) {
        Set<Throwable> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Throwable current = throwable; current != null && visited.add(current); current = current.getCause()) {
            if (current instanceof DuplicateKeyException) {
                return true;
            }
            if (current instanceof SQLException sqlException && isSqliteUniqueViolation(sqlException)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isSqliteUniqueViolation(SQLException e) {
        int code = e.getErrorCode();
        if (code == SQLITE_CONSTRAINT_UNIQUE || code == SQLITE_CONSTRAINT_PRIMARYKEY) {
            return true;
        }
        String message = e.getMessage();
        return message != null
                && (message.contains("SQLITE_CONSTRAINT_UNIQUE")
                || message.contains("SQLITE_CONSTRAINT_PRIMARYKEY")
                || message.contains("UNIQUE constraint failed")
                || message.contains("PRIMARY KEY constraint failed"));
    }

}