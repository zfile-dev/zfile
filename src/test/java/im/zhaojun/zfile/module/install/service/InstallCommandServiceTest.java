package im.zhaojun.zfile.module.install.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.util.ClientIpUtils;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.install.model.request.InstallSystemRequest;
import im.zhaojun.zfile.module.user.service.PasswordPolicyService;
import im.zhaojun.zfile.module.user.service.UserCommandService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("InstallCommandService 单元测试")
class InstallCommandServiceTest {

    private static final PasswordPolicyService.PreparedPassword PREPARED =
            new PasswordPolicyService.PreparedPassword(null, "new-hash", new Date(), "[]");

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private UserCommandService userCommandService;

    @InjectMocks
    private InstallCommandService installCommandService;

    @Test
    @DisplayName("写入站点名称、已初始化标记和推荐的客户端 IP 识别配置")
    void install_shouldWriteSiteConfig() {
        when(userCommandService.initAdminUser("admin", PREPARED)).thenReturn(true);

        installCommandService.install(createRequest(), PREPARED);

        ArgumentCaptor<SystemConfigDTO> captor = ArgumentCaptor.forClass(SystemConfigDTO.class);
        verify(systemConfigService).updateSystemConfig(captor.capture());
        assertEquals("ZFile", captor.getValue().getSiteName());
        assertTrue(captor.getValue().getInstalled());
        assertEquals(ClientIpUtils.RECOMMENDED_HEADERS, captor.getValue().getCustomClientIpHeaders());
        assertEquals(ClientIpUtils.RECOMMENDED_TRUSTED_PROXY_CIDRS, captor.getValue().getTrustedProxyCidrs());
    }

    @Test
    @DisplayName("管理员账号未更新时中止安装，不写入站点配置")
    void install_adminNotUpdated_shouldAbortWithoutWritingConfig() {
        when(userCommandService.initAdminUser("admin", PREPARED)).thenReturn(false);

        SystemException exception = assertThrows(SystemException.class,
                () -> installCommandService.install(createRequest(), PREPARED));

        assertEquals(ErrorCode.BIZ_SYSTEM_INIT_ERROR.getCode(), exception.getCode());
        verifyNoInteractions(systemConfigService);
    }

    private InstallSystemRequest createRequest() {
        InstallSystemRequest request = new InstallSystemRequest();
        request.setSiteName("ZFile");
        request.setUsername("admin");
        request.setPassword("password");
        return request;
    }

}