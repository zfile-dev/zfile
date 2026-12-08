package im.zhaojun.zfile.module.onlyoffice.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.diagnostic.service.PreviewAddressAnalyzer;
import im.zhaojun.zfile.module.diagnostic.service.PreviewReverseAccessProbe;
import im.zhaojun.zfile.module.diagnostic.service.PreviewReverseAccessProbe.ReverseAccessOutcome;
import im.zhaojun.zfile.module.diagnostic.service.PreviewReverseAccessProbe.ReverseAccessResult;
import im.zhaojun.zfile.module.onlyoffice.model.result.OnlyOfficeConfigTestResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link OnlyOfficePreviewAvailabilityService} 单元测试.
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("OnlyOffice 前台预览可用性预检测试")
class OnlyOfficePreviewAvailabilityServiceTest {

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private OnlyOfficeConfigTestService onlyOfficeConfigTestService;

    @Mock
    private PreviewReverseAccessProbe previewReverseAccessProbe;

    private OnlyOfficePreviewAvailabilityService availabilityService;

    private SystemConfigDTO systemConfig;

    @BeforeEach
    void setUp() {
        availabilityService = new OnlyOfficePreviewAvailabilityService(systemConfigService, new PreviewAddressAnalyzer(),
                onlyOfficeConfigTestService, previewReverseAccessProbe);

        systemConfig = new SystemConfigDTO();
        systemConfig.setOnlyOfficeSecret("secret");
        when(systemConfigService.getSystemConfig()).thenReturn(systemConfig);
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Nested
    @DisplayName("确定性阻断")
    class BlockingRiskTest {

        @Test
        @DisplayName("OnlyOffice 服务实测不可达时返回通用错误")
        void verify_serviceUnreachable_throwGenericError() {
            givenAddresses("http://10.0.0.20:8080", "http://10.0.0.10:8080");
            when(onlyOfficeConfigTestService.test("http://10.0.0.20:8080", "secret"))
                    .thenReturn(OnlyOfficeConfigTestResult.unreachable("连接失败", 10));

            BizException exception = assertThrows(BizException.class, availabilityService::verify);

            assertEquals(ErrorCode.BIZ_ONLYOFFICE_PREVIEW_UNAVAILABLE.getCode(), exception.getCode());
            assertEquals(ErrorCode.BIZ_ONLYOFFICE_PREVIEW_UNAVAILABLE.getMessage(), exception.getMessage());
            verifyNoInteractions(previewReverseAccessProbe);
        }

        @Test
        @DisplayName("OnlyOffice 实测明确无法反向访问时返回通用错误")
        void verify_reverseAccessRejected_throwGenericError() {
            givenAddresses("http://203.0.113.20:8080", "http://203.0.113.10:8080");
            givenHealthyService();
            givenProbeOutcome(ReverseAccessOutcome.REJECTED);

            BizException exception = assertThrows(BizException.class, availabilityService::verify);

            assertEquals(ErrorCode.BIZ_ONLYOFFICE_PREVIEW_UNAVAILABLE.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("HTTPS 页面加载 HTTP OnlyOffice 时返回通用错误")
        void verify_mixedContent_throwGenericError() {
            givenAddresses("http://10.0.0.20:8080", "https://1.1.1.1");
            bindOrigin("https://1.1.1.2");

            BizException exception = assertThrows(BizException.class, availabilityService::verify);

            assertEquals(ErrorCode.BIZ_ONLYOFFICE_PREVIEW_UNAVAILABLE.getCode(), exception.getCode());
            verifyNoInteractions(onlyOfficeConfigTestService, previewReverseAccessProbe);
        }

    }

    @Nested
    @DisplayName("可用或不确定拓扑")
    class AllowedRiskTest {

        @Test
        @DisplayName("反向访问实测成功时覆盖环回地址静态误判")
        void verify_confirmedProbeOverridesLoopbackFailure_pass() {
            givenAddresses("http://10.0.0.20:8080", "http://127.0.0.1:8080");
            givenHealthyService();
            givenProbeOutcome(ReverseAccessOutcome.CONFIRMED);

            assertDoesNotThrow(availabilityService::verify);
        }

        @Test
        @DisplayName("同一局域网未能确认回连时仅保留警告不阻断预览")
        void verify_inconclusivePrivateNetwork_pass() {
            givenAddresses("http://10.0.0.20:8080", "http://10.0.0.10:8080");
            givenHealthyService();
            givenProbeOutcome(ReverseAccessOutcome.INCONCLUSIVE);

            assertDoesNotThrow(availabilityService::verify);
        }

        @Test
        @DisplayName("同一配置在缓存期内只执行一次真实探测")
        void verify_sameConfigurationWithinCache_probeOnce() {
            givenAddresses("http://203.0.113.20:8080", "http://203.0.113.10:8080");
            givenHealthyService();
            givenProbeOutcome(ReverseAccessOutcome.CONFIRMED);

            assertDoesNotThrow(availabilityService::verify);
            assertDoesNotThrow(availabilityService::verify);

            verify(onlyOfficeConfigTestService, times(1))
                    .test("http://203.0.113.20:8080", "secret");
            verify(previewReverseAccessProbe, times(1))
                    .probeOnlyOffice("http://203.0.113.20:8080", "secret", "http://203.0.113.10:8080");
        }

    }

    private void givenAddresses(String serviceUrl, String backendUrl) {
        systemConfig.setOnlyOfficeUrl(serviceUrl);
        when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn(backendUrl);
    }

    private void givenHealthyService() {
        when(onlyOfficeConfigTestService.test(systemConfig.getOnlyOfficeUrl(), "secret"))
                .thenReturn(OnlyOfficeConfigTestResult.withSecret(true, true, "8.0", "校验通过", 5));
    }

    private void givenProbeOutcome(ReverseAccessOutcome outcome) {
        when(previewReverseAccessProbe.probeOnlyOffice(
                systemConfig.getOnlyOfficeUrl(), "secret", systemConfigService.getAxiosFromDomainOrSetting()))
                .thenReturn(new ReverseAccessResult(outcome, "探测结果", null, 10));
    }

    private void bindOrigin(String origin) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Origin", origin);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

}