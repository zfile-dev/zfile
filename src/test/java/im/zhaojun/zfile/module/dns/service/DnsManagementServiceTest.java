package im.zhaojun.zfile.module.dns.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.dns.enums.DnsModeEnum;
import im.zhaojun.zfile.module.dns.enums.DnsTestModeEnum;
import im.zhaojun.zfile.module.dns.request.DnsTestRequest;
import im.zhaojun.zfile.module.dns.request.UpdateDnsSettingRequest;
import im.zhaojun.zfile.module.dns.result.DnsCheckResult;
import im.zhaojun.zfile.module.dns.result.DnsStatusResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.net.InetAddress;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link DnsManagementService} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("DnsManagementService 单元测试")
class DnsManagementServiceTest {

    @Mock
    private SystemConfigService systemConfigService;

    private DnsManagementService dnsManagementService;

    private FakeDnsResolverClient dnsResolverClient;

    private SystemConfigDTO currentConfig;

    @BeforeEach
    void setUp() {
        currentConfig = new SystemConfigDTO();
        dnsResolverClient = new FakeDnsResolverClient();
        dnsManagementService = new DnsManagementService(systemConfigService, dnsResolverClient);
    }

    private void stubConfigRead() {
        when(systemConfigService.getSystemConfig()).thenAnswer(_ -> currentConfig);
    }

    private void stubConfigReadAndUpdate() {
        stubConfigRead();
        doAnswer(invocation -> {
            applyUpdate(invocation.getArgument(0));
            return null;
        }).when(systemConfigService).updateSystemConfig(any(SystemConfigDTO.class));
    }

    @Nested
    @DisplayName("getDnsStatus")
    class GetDnsStatusTest {

        @Test
        @DisplayName("未配置模式时应按系统 DNS 返回状态，检测摘要取自最近一次检测详情")
        void getDnsStatus_modeNull_shouldUseSystemMode() {
            stubConfigRead();
            currentConfig.setDnsLastCheckDetails(createCheckResult(1710000000000L, "success", "系统 DNS 工作正常"));

            DnsStatusResult result = dnsManagementService.getDnsStatus();

            assertEquals(DnsModeEnum.SYSTEM, result.getDnsMode());
            assertEquals(1710000000000L, result.getLastCheckTime());
            assertEquals("success", result.getLastCheckStatus());
            assertEquals("系统 DNS 工作正常", result.getLastCheckMessage());
        }

        @Test
        @DisplayName("尚无检测详情时返回未检测状态")
        void getDnsStatus_noDetails_shouldReturnUnchecked() {
            stubConfigRead();
            DnsStatusResult result = dnsManagementService.getDnsStatus();

            assertNull(result.getLastCheckTime());
            assertEquals("unknown", result.getLastCheckStatus());
            assertEquals("尚未检测", result.getLastCheckMessage());
        }

        @Test
        @DisplayName("默认未设置开关时状态应返回 false")
        void getDnsStatus_notifyFlagUnset_shouldReturnFalse() {
            stubConfigRead();
            DnsStatusResult result = dnsManagementService.getDnsStatus();

            assertEquals(false, result.getLoginNotifyDisabled());
        }

    }

    @Nested
    @DisplayName("updateDnsSetting")
    class UpdateDnsSettingTest {

        @ParameterizedTest
        @ValueSource(strings = {" ", "bad host!", "8.8.8.8:99999", "[::1"})
        @DisplayName("自定义模式地址为空或格式错误时拒绝保存")
        void updateDnsSetting_customInvalidServer_shouldThrowWithoutSaving(String server) {
            UpdateDnsSettingRequest request = new UpdateDnsSettingRequest();
            request.setDnsMode(DnsModeEnum.CUSTOM);
            request.setCustomDnsServer(server);

            BizException exception = assertThrows(BizException.class,
                    () -> dnsManagementService.updateDnsSetting(request));

            assertEquals(ErrorCode.BIZ_BAD_REQUEST.getCode(), exception.getCode());
            verify(systemConfigService, never()).updateSystemConfig(any(SystemConfigDTO.class));
        }

        @Test
        @DisplayName("系统 DNS 正常时应保存成功检测状态")
        void updateDnsSetting_systemSuccess_shouldSaveSuccessStatus() {
            stubConfigReadAndUpdate();
            UpdateDnsSettingRequest request = new UpdateDnsSettingRequest();
            request.setDnsMode(DnsModeEnum.SYSTEM);

            DnsStatusResult result = dnsManagementService.updateDnsSetting(request);

            assertEquals(DnsModeEnum.SYSTEM, result.getDnsMode());
            assertEquals("success", result.getLastCheckStatus());
            assertEquals("系统 DNS 工作正常", result.getLastCheckMessage());
        }

    }

    @Nested
    @DisplayName("testDns")
    class TestDnsTest {

        @Test
        @DisplayName("双路测试系统成功、自定义失败时应返回 warn")
        void testDns_bothSystemSuccessCustomFail_shouldWarn() {
            dnsResolverClient.customIps = new String[0];
            DnsTestRequest request = new DnsTestRequest();
            request.setMode(DnsTestModeEnum.BOTH);
            request.setDomain("example.com");
            request.setCustomDnsServer("223.5.5.5");

            DnsCheckResult result = dnsManagementService.testDns(request);

            assertEquals("warn", result.getStatus());
            assertEquals("系统 DNS 解析成功，自定义 DNS 解析失败", result.getMessage());
            assertEquals(true, result.getSystemResolve().getSuccess());
            assertEquals(false, result.getCustomResolve().getSuccess());
        }

    }

    @Nested
    @DisplayName("checkDnsOnStartup")
    class CheckDnsOnStartupTest {

        @Test
        @DisplayName("启动自检异常不应影响应用运行")
        void checkDnsOnStartup_exception_shouldNotBubbleUp() {
            when(systemConfigService.getSystemConfig()).thenThrow(new IllegalStateException("读取配置失败"));

            assertDoesNotThrow(() -> dnsManagementService.checkDnsOnStartup());
        }

    }

    /**
     * 模拟真实 {@code buildChanges} 的「跳过 null 字段」语义：DTO 中为 null 的字段视为不变。
     */
    private void applyUpdate(SystemConfigDTO updateConfig) {
        if (updateConfig.getDnsMode() != null) {
            currentConfig.setDnsMode(updateConfig.getDnsMode());
        }
        if (updateConfig.getCustomDnsServer() != null) {
            currentConfig.setCustomDnsServer(updateConfig.getCustomDnsServer());
        }
        if (updateConfig.getDnsLastCheckDetails() != null) {
            currentConfig.setDnsLastCheckDetails(updateConfig.getDnsLastCheckDetails());
        }
        if (updateConfig.getDnsLoginNotifyDisabled() != null) {
            currentConfig.setDnsLoginNotifyDisabled(updateConfig.getDnsLoginNotifyDisabled());
        }
    }

    @Nested
    @DisplayName("updateLoginNotifyDisabled")
    class UpdateLoginNotifyDisabledTest {

        @Test
        @DisplayName("关闭登录提醒时应持久化开关且不触发重新检测")
        void updateLoginNotifyDisabled_disable_shouldPersistFlagWithoutRecheck() {
            stubConfigReadAndUpdate();
            currentConfig.setDnsLastCheckDetails(createCheckResult(1710000000000L, "warn",
                    "系统 DNS 解析失败，建议配置自定义 DNS"));

            DnsStatusResult result = dnsManagementService.updateLoginNotifyDisabled(true);

            assertEquals(true, result.getLoginNotifyDisabled());
            // 未触发重新检测：沿用既有检测状态与摘要，不被覆盖
            assertEquals("warn", result.getLastCheckStatus());
            assertEquals("系统 DNS 解析失败，建议配置自定义 DNS", result.getLastCheckMessage());
        }

        @Test
        @DisplayName("重新开启登录提醒时开关应持久化为 false")
        void updateLoginNotifyDisabled_enable_shouldPersistFalse() {
            stubConfigReadAndUpdate();
            currentConfig.setDnsLoginNotifyDisabled(true);

            DnsStatusResult result = dnsManagementService.updateLoginNotifyDisabled(false);

            assertEquals(false, result.getLoginNotifyDisabled());
        }

    }

    private DnsCheckResult createCheckResult(long checkTime, String status, String message) {
        DnsCheckResult checkResult = new DnsCheckResult();
        checkResult.setCheckTime(checkTime);
        checkResult.setStatus(status);
        checkResult.setMessage(message);
        return checkResult;
    }

    private static class FakeDnsResolverClient implements DnsResolverClient {

        private List<String> systemServers = List.of("system-dns");

        private String[] customIps = new String[]{"2.2.2.2"};

        @Override
        public List<String> getSystemDnsServers() {
            return systemServers;
        }

        @Override
        public InetAddress[] resolveBySystemDns(String domain) throws Exception {
            return new InetAddress[]{InetAddress.getByName("1.1.1.1")};
        }

        @Override
        public String[] resolveByCustomDns(String domain, String dnsServer) {
            return customIps;
        }

    }

}