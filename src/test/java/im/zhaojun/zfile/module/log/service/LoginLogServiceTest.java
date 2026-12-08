package im.zhaojun.zfile.module.log.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import im.zhaojun.zfile.module.log.mapper.LoginLogMapper;
import im.zhaojun.zfile.module.log.model.entity.LoginLog;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link LoginLogService} 单元测试.
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("LoginLogService 单元测试")
class LoginLogServiceTest {

    @Mock
    private LoginLogMapper loginLogMapper;

    @Mock
    private AuditLogService auditLogService;

    @InjectMocks
    private LoginLogService loginLogService;

    @Nested
    @DisplayName("删除登录日志")
    class DeleteLoginLogTest {

        @Test
        @DisplayName("单条删除应返回实际数量并写入审计日志")
        void removeById_shouldReturnDeletedCountAndAudit() {
            when(loginLogMapper.deleteById(10)).thenReturn(1);

            int deletedCount = loginLogService.removeById(10);

            assertEquals(1, deletedCount);
            verify(auditLogService).success(eq(AuditLogActionEnum.LOGIN_LOG_DELETE), eq("LOGIN_LOG"),
                    eq(10), isNull(), eq("删除登录日志，共 1 条"));
        }

        @Test
        @DisplayName("批量删除应返回实际数量并写入审计日志")
        void removeBatchByIds_shouldReturnDeletedCountAndAudit() {
            List<Integer> ids = List.of(1, 2, 3);
            when(loginLogMapper.deleteByIds(ids)).thenReturn(2);

            int deletedCount = loginLogService.removeBatchByIds(ids);

            assertEquals(2, deletedCount);
            verify(auditLogService).success(eq(AuditLogActionEnum.LOGIN_LOG_BATCH_DELETE), eq("LOGIN_LOG"),
                    isNull(), isNull(), eq("批量删除登录日志，共 2 条"));
        }

        @Test
        @DisplayName("按条件删除应返回实际数量并写入审计日志")
        void deleteByQueryWrapper_shouldReturnDeletedCountAndAudit() {
            LambdaQueryWrapper<LoginLog> queryWrapper = new LambdaQueryWrapper<>();
            when(loginLogMapper.delete(queryWrapper)).thenReturn(4);

            int deletedCount = loginLogService.deleteByQueryWrapper(queryWrapper);

            assertEquals(4, deletedCount);
            verify(auditLogService).success(eq(AuditLogActionEnum.LOGIN_LOG_BATCH_DELETE), eq("LOGIN_LOG"),
                    isNull(), isNull(), eq("按查询条件删除登录日志，共 4 条"));
        }

    }

}