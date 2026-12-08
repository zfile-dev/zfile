package im.zhaojun.zfile.module.user.context;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * {@link UserExecutionContext} 单元测试。
 */
@DisplayName("UserExecutionContext 单元测试")
class UserExecutionContextTest {

    @Test
    @DisplayName("后台任务结束后应清理用户上下文")
    void runAs_taskFinished_shouldClearContext() {
        Integer result = UserExecutionContext.runAs(7, UserExecutionContext::getUserId);

        assertEquals(7, result);
        assertNull(UserExecutionContext.getUserId());
    }

    @Test
    @DisplayName("嵌套任务结束后应恢复外层用户上下文")
    void runAs_nestedTask_shouldRestoreOuterContext() {
        Integer result = UserExecutionContext.runAs(7, () -> {
            assertEquals(8, UserExecutionContext.runAs(8, UserExecutionContext::getUserId));
            return UserExecutionContext.getUserId();
        });

        assertEquals(7, result);
        assertNull(UserExecutionContext.getUserId());
    }

}