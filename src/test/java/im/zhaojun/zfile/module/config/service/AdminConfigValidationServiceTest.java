package im.zhaojun.zfile.module.config.service;

import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.model.request.UpdateAccessSettingRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateLinkSettingRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateSecuritySettingRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateSessionConfigRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateShareConfigRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateUploadSettingRequest;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.user.service.login.TurnstileVerifyService;
import im.zhaojun.zfile.module.user.service.login.TurnstileVerifyService.TurnstileConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 后台配置校验服务测试
 *
 * @author zhaojun
 */
@DisplayName("后台配置校验服务测试")
@ExtendWith(MockitoExtension.class)
class AdminConfigValidationServiceTest {

    @Mock
    private StorageSourceService storageSourceService;

    @Mock
    private TurnstileVerifyService turnstileVerifyService;

    @InjectMocks
    private AdminConfigValidationService service;

    @Nested
    @DisplayName("直链设置")
    class LinkSettingTest {

        @Test
        @DisplayName("只更新下载日志开关时不要求直链前缀")
        void validateLinkSetting_logSwitchOnly_shouldPass() {
            UpdateLinkSettingRequest request = new UpdateLinkSettingRequest();
            request.setRecordPreviewLog(true);

            assertDoesNotThrow(() -> service.validateLinkSetting(request));
            verifyNoInteractions(storageSourceService);
        }

        @Test
        @DisplayName("显式提交空直链前缀仍应拒绝")
        void validateLinkSetting_emptyPrefix_shouldThrow() {
            UpdateLinkSettingRequest request = new UpdateLinkSettingRequest();
            request.setDirectLinkPrefix("");

            assertThrows(BizException.class, () -> service.validateLinkSetting(request));
        }

        @Test
        @DisplayName("直链前缀命中前端固定路由时应拒绝")
        void validateLinkSetting_reservedFavorite_shouldThrow() {
            UpdateLinkSettingRequest request = new UpdateLinkSettingRequest();
            request.setDirectLinkPrefix("Favorite");

            BizException exception = assertThrows(BizException.class, () -> service.validateLinkSetting(request));

            assertEquals(ErrorCode.BIZ_DIRECT_LINK_PREFIX_INVALID.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("默认直链前缀应允许保留")
        void validateLinkSetting_defaultPrefix_shouldPass() {
            UpdateLinkSettingRequest request = new UpdateLinkSettingRequest();
            request.setDirectLinkPrefix("directlink");
            when(storageSourceService.findAllOrderByOrderNum()).thenReturn(List.of());

            assertDoesNotThrow(() -> service.validateLinkSetting(request));
        }

        @Test
        @DisplayName("直链前缀包含斜杠时应拒绝")
        void validateLinkSetting_multiplePathSegments_shouldThrow() {
            UpdateLinkSettingRequest request = new UpdateLinkSettingRequest();
            request.setDirectLinkPrefix("download/path");

            BizException exception = assertThrows(BizException.class, () -> service.validateLinkSetting(request));

            assertEquals(ErrorCode.BIZ_DIRECT_LINK_PREFIX_INVALID.getCode(), exception.getCode());
        }

    }

    @Nested
    @DisplayName("安全设置")
    class SecuritySettingTest {

        static Stream<Arguments> loginTurnstileRequests() {
            return Stream.of(
                    Arguments.of(Named.of("未提交开关和 Key 时沿用当前配置", securityRequest(null, null, null, null)),
                            true, new TurnstileConfig(true, "site-key", "secret")),
                    Arguments.of(Named.of("关闭并修改 Key", securityRequest(false, "new-site-key", "new-secret", null)),
                            true, new TurnstileConfig(false, "new-site-key", "new-secret")),
                    Arguments.of(Named.of("当前未启用时开启并沿用 Key", securityRequest(true, null, null, null)),
                            false, new TurnstileConfig(true, "site-key", "secret")),
                    Arguments.of(Named.of("Secret Key 为空白时沿用当前值", securityRequest(null, null, "  ", null)),
                            true, new TurnstileConfig(true, "site-key", "secret")),
                    Arguments.of(Named.of("替换 Secret Key", securityRequest(null, null, "new-secret", null)),
                            true, new TurnstileConfig(true, "site-key", "new-secret")),
                    Arguments.of(Named.of("清空 Secret Key", securityRequest(null, null, "new-secret", true)),
                            true, new TurnstileConfig(true, "site-key", "")));
        }

        private static UpdateSecuritySettingRequest securityRequest(Boolean enable, String siteKey, String secretKey,
                                                                    Boolean clearSecretKey) {
            UpdateSecuritySettingRequest request = new UpdateSecuritySettingRequest();
            request.setLoginTurnstileEnable(enable);
            request.setLoginTurnstileSiteKey(siteKey);
            request.setLoginTurnstileSecretKey(secretKey);
            request.setClearLoginTurnstileSecretKey(clearSecretKey);
            request.setLoginTurnstileToken("turnstile-token");
            return request;
        }

        @ParameterizedTest
        @MethodSource("loginTurnstileRequests")
        @DisplayName("请求中的登录 Turnstile 字段与当前配置合并为待保存配置后交给 Turnstile 校验")
        void verifyLoginTurnstileConfigIfRequired_mergesRequestWithCurrentConfig(UpdateSecuritySettingRequest request,
                                                                               boolean currentEnabled,
                                                                               TurnstileConfig expectedUpdated) {
            SystemConfigDTO currentConfig = enabledTurnstileConfig();
            currentConfig.setLoginTurnstileEnable(currentEnabled);

            service.verifyLoginTurnstileConfigIfRequired(request, currentConfig, "10.0.0.8");

            verify(turnstileVerifyService).verifyConfigIfChanged(
                    new TurnstileConfig(currentEnabled, "site-key", "secret"), expectedUpdated,
                    "turnstile-token", "10.0.0.8", "login_config");
        }

        @Test
        @DisplayName("未传 Turnstile secret 时应保持原值")
        void applySecuritySensitiveFields_withoutTurnstileSecret_keepOriginalByNull() {
            UpdateSecuritySettingRequest request = new UpdateSecuritySettingRequest();

            SystemConfigDTO target = new SystemConfigDTO();
            service.applySecuritySensitiveFields(request, target);

            assertNull(target.getLoginTurnstileSecretKey());
        }

        private SystemConfigDTO enabledTurnstileConfig() {
            SystemConfigDTO config = new SystemConfigDTO();
            config.setLoginTurnstileEnable(true);
            config.setLoginTurnstileSiteKey("site-key");
            config.setLoginTurnstileSecretKey("secret");
            return config;
        }

    }

    @Nested
    @DisplayName("会话设置")
    class SessionSettingTest {

        @Test
        @DisplayName("默认值不在可选项中时应抛出异常")
        void validateSessionSetting_defaultNotInOptions_throwBizException() {
            UpdateSessionConfigRequest request = new UpdateSessionConfigRequest();
            request.setSessionExpireOptions(List.of(0, 60, -1));
            request.setSessionExpireDefault(1440);

            assertThrows(BizException.class, () -> service.validateSessionSetting(request));
        }

    }

    @Nested
    @DisplayName("上传设置")
    class UploadSettingTest {

        @TempDir
        Path tempDir;

        @Test
        @DisplayName("改为当前运行账户无法写入的缓存路径时应拒绝")
        void validateUploadSetting_newUnavailablePath_shouldThrow() throws IOException {
            Path blockedPath = Files.writeString(tempDir.resolve("tus"), "occupied");
            UpdateUploadSettingRequest request = new UpdateUploadSettingRequest();
            request.setTusStoragePath(blockedPath.toString());

            BizException exception = assertThrows(BizException.class,
                    () -> service.validateUploadSetting(request, new SystemConfigDTO()));

            assertEquals(ErrorCode.BIZ_TUS_STORAGE_PATH_UNAVAILABLE.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("已保存的不可用缓存路径未改动时不阻止保存其他上传设置")
        void validateUploadSetting_unchangedUnavailablePath_shouldPass() throws IOException {
            Path blockedPath = Files.writeString(tempDir.resolve("tus"), "occupied");
            SystemConfigDTO currentConfig = new SystemConfigDTO();
            currentConfig.setTusStoragePath(blockedPath.toString());
            UpdateUploadSettingRequest request = new UpdateUploadSettingRequest();
            request.setTusStoragePath(blockedPath.toString());
            request.setMaxFileUploads(3);

            assertDoesNotThrow(() -> service.validateUploadSetting(request, currentConfig));
        }

        @Test
        @DisplayName("改为可写的缓存路径时应通过")
        void validateUploadSetting_newWritablePath_shouldPass() {
            UpdateUploadSettingRequest request = new UpdateUploadSettingRequest();
            request.setTusStoragePath(tempDir.resolve("tus").toString());

            assertDoesNotThrow(() -> service.validateUploadSetting(request, new SystemConfigDTO()));
        }

    }

    @Nested
    @DisplayName("分享设置")
    class ShareSettingTest {

        @Test
        @DisplayName("默认值不在可选项中时应抛出异常")
        void validateShareSetting_defaultNotInOptions_throwBizException() {
            UpdateShareConfigRequest request = new UpdateShareConfigRequest();
            request.setShareExpireOptions(List.of(-1, 10080, -2));
            request.setShareExpireDefault(43200);

            assertThrows(BizException.class, () -> service.validateShareSetting(request));
        }

        @Test
        @DisplayName("默认值为自定义(-2)时应抛出异常")
        void validateShareSetting_defaultCustom_throwBizException() {
            UpdateShareConfigRequest request = new UpdateShareConfigRequest();
            request.setShareExpireOptions(List.of(-1, 10080, -2));
            request.setShareExpireDefault(-2);

            assertThrows(BizException.class, () -> service.validateShareSetting(request));
        }

    }

    @Nested
    @DisplayName("访问控制设置")
    class AccessSettingTest {

        @Test
        @DisplayName("合法 IP 与 CIDR 规则应通过")
        void validateAccessSetting_validIpRules_pass() {
            UpdateAccessSettingRequest request = new UpdateAccessSettingRequest();
            request.setAccessIpBlocklist("127.0.0.1\n192.168.1.0/24\n2001:db8::1/128");
            request.setAccessUaBlocklist("curl\nMozilla");

            assertDoesNotThrow(() -> service.validateAccessSetting(
                    request, request("203.0.113.10", null, null)));
        }

        @Test
        @DisplayName("非法 IP 规则应抛出异常")
        void validateAccessSetting_invalidIpRule_throwBizException() {
            UpdateAccessSettingRequest request = new UpdateAccessSettingRequest();
            request.setAccessIpBlocklist("300.1.1.1");

            assertThrows(BizException.class,
                    () -> service.validateAccessSetting(request, null));
        }

        @Test
        @DisplayName("超长 UA 规则应抛出异常")
        void validateAccessSetting_uaRuleTooLong_throwBizException() {
            UpdateAccessSettingRequest request = new UpdateAccessSettingRequest();
            request.setAccessUaBlocklist("a".repeat(513));

            assertThrows(BizException.class,
                    () -> service.validateAccessSetting(request, null));
        }

        @Test
        @DisplayName("当前 TCP 对端命中可信代理但请求头无有效 IP 时允许保存")
        void validateAccessSetting_trustedProxyWithoutClientIp_pass() {
            UpdateAccessSettingRequest request = new UpdateAccessSettingRequest();
            request.setCustomClientIpHeaders("X-Forwarded-For");
            request.setTrustedProxyCidrs("10.0.0.0/8");

            service.validateAccessSetting(request, request("10.0.0.5", null, null));

            assertEquals("X-Forwarded-For", request.getCustomClientIpHeaders());
            assertEquals("10.0.0.0/8", request.getTrustedProxyCidrs());
        }

        @Test
        @DisplayName("当前 TCP 对端命中可信代理且请求头可解析时允许保存")
        void validateAccessSetting_trustedProxyWithClientIp_pass() {
            UpdateAccessSettingRequest request = new UpdateAccessSettingRequest();
            request.setCustomClientIpHeaders("X-Forwarded-For");
            request.setTrustedProxyCidrs("10.0.0.0/8");

            service.validateAccessSetting(
                    request, request("10.0.0.5", "X-Forwarded-For", "198.51.100.8"));

            assertEquals("X-Forwarded-For", request.getCustomClientIpHeaders());
            assertEquals("10.0.0.0/8", request.getTrustedProxyCidrs());
        }

        @Test
        @DisplayName("可信代理 CIDR 格式非法时拒绝保存")
        void validateAccessSetting_invalidTrustedProxyRule_throwBizException() {
            UpdateAccessSettingRequest request = new UpdateAccessSettingRequest();
            request.setCustomClientIpHeaders("X-Forwarded-For");
            request.setTrustedProxyCidrs("10.0.0.0/33");

            assertThrows(BizException.class,
                    () -> service.validateAccessSetting(request, null));
        }

        @Test
        @DisplayName("可信代理 CIDR 覆盖全部地址时允许保存")
        void validateAccessSetting_trustAllProxyRule_pass() {
            UpdateAccessSettingRequest request = new UpdateAccessSettingRequest();
            request.setCustomClientIpHeaders("X-Forwarded-For");
            request.setTrustedProxyCidrs("0.0.0.0/0\n::/0");

            service.validateAccessSetting(request, request("127.0.0.1", null, null));

            assertEquals("0.0.0.0/0\n::/0", request.getTrustedProxyCidrs());
        }

    }

    private jakarta.servlet.http.HttpServletRequest request(
            String remoteAddress, String headerName, String headerValue) {
        jakarta.servlet.http.HttpServletRequest request =
                org.mockito.Mockito.mock(jakarta.servlet.http.HttpServletRequest.class);
        org.mockito.Mockito.when(request.getRemoteAddr()).thenReturn(remoteAddress);
        if (headerName != null) {
            org.mockito.Mockito.when(request.getHeader(headerName)).thenReturn(headerValue);
        }
        return request;
    }

}