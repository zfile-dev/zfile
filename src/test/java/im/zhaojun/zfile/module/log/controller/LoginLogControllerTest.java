package im.zhaojun.zfile.module.log.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.link.model.request.QueryLoginLogRequest;
import im.zhaojun.zfile.module.log.model.entity.LoginLog;
import im.zhaojun.zfile.module.log.model.request.UpdateLoginLogConfigRequest;
import im.zhaojun.zfile.module.log.service.LoginLogService;
import im.zhaojun.zfile.module.user.model.enums.LoginLogModeEnum;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("登录日志控制器测试")
class LoginLogControllerTest {

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private LoginLogService loginLogService;

    private LoginLogController controller;

    @BeforeEach
    void setUp() {
        controller = new LoginLogController(loginLogService, systemConfigService);
    }

    @Nested
    @DisplayName("登录日志配置")
    class LoginLogConfigTest {

        @Test
        @DisplayName("更新配置只写入登录日志模式")
        void updateConfig_updatesOnlyLoginLogMode() {
            UpdateLoginLogConfigRequest request = new UpdateLoginLogConfigRequest();
            request.setLoginLogMode(LoginLogModeEnum.IGNORE_SUCCESS_PWD);

            controller.updateConfig(request);

            ArgumentCaptor<SystemConfigDTO> captor = ArgumentCaptor.forClass(SystemConfigDTO.class);
            verify(systemConfigService).updateSystemConfig(captor.capture());
            assertEquals(LoginLogModeEnum.IGNORE_SUCCESS_PWD, captor.getValue().getLoginLogMode());
        }

    }

    @Nested
    @DisplayName("登录日志列表")
    class LoginLogListTest {

        @Test
        @DisplayName("列表固定按创建时间倒序")
        void list_shouldOrderByCreateTimeDesc() {
            Page<LoginLog> page = new Page<>(1, 10, 0);
            page.setRecords(List.of());
            when(loginLogService.selectPage(any(), any())).thenReturn(page);

            controller.list(new QueryLoginLogRequest());

            @SuppressWarnings("unchecked")
            ArgumentCaptor<Page<LoginLog>> pageCaptor = ArgumentCaptor.forClass(Page.class);
            verify(loginLogService).selectPage(pageCaptor.capture(), any());
            assertEquals("create_time", pageCaptor.getValue().orders().getFirst().getColumn());
            assertFalse(pageCaptor.getValue().orders().getFirst().isAsc());
        }

    }

}