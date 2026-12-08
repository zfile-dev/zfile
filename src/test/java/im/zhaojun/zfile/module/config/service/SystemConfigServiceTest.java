package im.zhaojun.zfile.module.config.service;

import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.user.constant.SessionConstant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("系统配置 Service")
class SystemConfigServiceTest {

    @Mock
    private SystemConfigQueryService systemConfigQueryService;

    @InjectMocks
    private SystemConfigService systemConfigService;

    @Test
    @DisplayName("会话有效期为空时使用系统默认值")
    void calculateSessionTimeoutSeconds_nullInput_shouldUseDefault() {
        SystemConfigService service = createService(config(List.of(0, 60), 60));

        long result = service.calculateSessionTimeoutSeconds(null);

        assertEquals(3600L, result);
    }

    @Test
    @DisplayName("显式传入不在允许列表中的有效期时拒绝登录")
    void calculateSessionTimeoutSeconds_notAllowed_shouldReject() {
        SystemConfigService service = createService(config(List.of(0, 60), 60));

        BizException exception = assertThrows(BizException.class, () -> service.calculateSessionTimeoutSeconds(1440));

        assertEquals("41000", exception.getCode());
    }

    @Test
    @DisplayName("会话配置缺失时不使用固定默认值")
    void calculateSessionTimeoutSeconds_missingConfig_shouldReject() {
        SystemConfigService service = createService(config(null, null));

        BizException exception = assertThrows(BizException.class, () -> service.calculateSessionTimeoutSeconds(null));

        assertEquals("50000", exception.getCode());
    }

    @Test
    @DisplayName("永不过期返回 Sa-Token 永不过期值")
    void calculateSessionTimeoutSeconds_neverExpire() {
        SystemConfigService service = createService(config(List.of(-1, 60), 60));

        long result = service.calculateSessionTimeoutSeconds(SessionConstant.SESSION_NEVER_EXPIRE);

        assertEquals(SessionConstant.SESSION_NEVER_EXPIRE, result);
    }

    @Test
    @DisplayName("仅本次会话返回服务端兜底过期时间")
    void calculateSessionTimeoutSeconds_currentOnly() {
        SystemConfigService service = createService(config(List.of(0, 60), 60));

        long result = service.calculateSessionTimeoutSeconds(SessionConstant.SESSION_CURRENT_ONLY);

        assertEquals(SessionConstant.SESSION_CURRENT_ONLY_TIMEOUT_SECONDS, result);
    }

    @Test
    @DisplayName("错误页参数中的特殊字符被严格编码")
    void getErrorPageUrl_specialCharacters_shouldEncodeQuery() {
        SystemConfigDTO config = config(List.of(0, 60), 60);
        config.setFrontDomain("https://zfile.example.com");
        SystemConfigService service = createService(config);

        String result = service.getErrorPageUrl("E+1", "解析 a+b & c 失败");

        assertEquals("https://zfile.example.com/500?code=E%2B1&message=%E8%A7%A3%E6%9E%90%20a%2Bb%20%26%20c%20%E5%A4%B1%E8%B4%A5", result);
    }

    private SystemConfigService createService(SystemConfigDTO config) {
        when(systemConfigQueryService.getSystemConfig()).thenReturn(config);
        return systemConfigService;
    }

    private SystemConfigDTO config(List<Integer> options, Integer defaultValue) {
        SystemConfigDTO config = new SystemConfigDTO();
        config.setSessionExpireOptions(options);
        config.setSessionExpireDefault(defaultValue);
        return config;
    }

}