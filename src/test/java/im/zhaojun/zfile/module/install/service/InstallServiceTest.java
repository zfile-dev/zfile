package im.zhaojun.zfile.module.install.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.install.model.request.InstallSystemRequest;
import im.zhaojun.zfile.module.user.service.PasswordPolicyService;
import im.zhaojun.zfile.module.user.service.UserService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("InstallService 单元测试")
class InstallServiceTest {

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private UserService userService;

    @Mock
    private InstallCommandService installCommandService;

    @InjectMocks
    private InstallService installService;

    @Test
    @DisplayName("安装状态为空时按未安装处理，把事务外准备的密码交给写入事务")
    void install_installedIsNull_shouldWritePreparedPassword() {
        PasswordPolicyService.PreparedPassword prepared =
                new PasswordPolicyService.PreparedPassword(null, "new-hash", new Date(), "[]");
        when(systemConfigService.getSystemConfig()).thenReturn(new SystemConfigDTO());
        when(userService.prepareAdminPassword("password")).thenReturn(prepared);
        InstallSystemRequest request = createRequest();

        installService.install(request);

        verify(installCommandService).install(request, prepared);
    }

    @Test
    @DisplayName("系统已初始化时拒绝安装，不校验密码也不写入")
    void install_alreadyInstalled_shouldRejectBeforePreparingPassword() {
        SystemConfigDTO config = new SystemConfigDTO();
        config.setInstalled(true);
        when(systemConfigService.getSystemConfig()).thenReturn(config);

        BizException exception = assertThrows(BizException.class, () -> installService.install(createRequest()));

        assertEquals(ErrorCode.BIZ_SYSTEM_ALREADY_INIT.getCode(), exception.getCode());
        verifyNoInteractions(userService, installCommandService);
    }

    private InstallSystemRequest createRequest() {
        InstallSystemRequest request = new InstallSystemRequest();
        request.setSiteName("ZFile");
        request.setUsername("admin");
        request.setPassword("password");
        return request;
    }

}