package im.zhaojun.zfile.module.storage.service.base;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.RestClientParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.NetworkProxyService;
import im.zhaojun.zfile.module.storage.testutil.ScriptedHttpBackend;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("AbstractOAuthRestClientService RestClient 脚手架")
class AbstractOAuthRestClientServiceTest {

    private static final String API = "https://api.example.com/me";

    @Nested
    @DisplayName("请求异常翻译")
    class ExecuteWithTranslate {

        @Test
        @DisplayName("服务商返回错误状态码时信息含状态码与脱敏响应摘要，不原样拼入响应体")
        void responseError_summarizesBody() {
            StubService service = new StubService();
            HttpClientErrorException error = HttpClientErrorException.create(HttpStatus.FORBIDDEN, "Forbidden",
                    HttpHeaders.EMPTY, "{\"error\":\"quota\",\"access_token\":\"secret-token-value\"}".getBytes(StandardCharsets.UTF_8),
                    StandardCharsets.UTF_8);

            SystemException e = assertThrows(SystemException.class, () -> service.executeWithTranslate(() -> {
                throw error;
            }));

            assertEquals("statusCode: 403, responseBody: JSON object: error=string(length=5), access_token=***", e.getMessage());
            assertFalse(e.getMessage().contains("secret-token-value"));
            assertSame(error, e.getCause());
            assertEquals(ErrorCode.SYSTEM_ERROR.getCode(), e.getCode());
        }

        @Test
        @DisplayName("传输失败时信息保留原始原因")
        void transportError_keepsReason() {
            StubService service = new StubService();
            ResourceAccessException error = new ResourceAccessException("I/O error on GET request: connection reset");

            SystemException e = assertThrows(SystemException.class, () -> service.executeWithTranslate(() -> {
                throw error;
            }));

            assertEquals("请求失败: I/O error on GET request: connection reset", e.getMessage());
            assertSame(error, e.getCause());
            assertEquals(ErrorCode.SYSTEM_ERROR.getCode(), e.getCode());
        }

    }

    @Nested
    @DisplayName("令牌端点请求")
    class ExecuteTokenRequest {

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {
                "{\"error\":\"invalid_grant\",\"error_description\":\"Token has been expired or revoked.\"}|刷新失败: invalid_grant (Token has been expired or revoked.)",
                "{\"error\":\"unauthorized_client\"}|刷新失败: unauthorized_client",
                "{\"error\":\"\",\"error_description\":\"x\"}|statusCode: 400, responseBody: JSON object: error=string(length=0), error_description=string(length=1)",
                "{\"message\":\"denied\"}|statusCode: 400, responseBody: JSON object: message=string(length=6)",
                "<html>busy</html>|statusCode: 400, responseBody: 非 JSON 响应, length=17, preview=<html>busy</html>"})
        @DisplayName("端点返回 OAuth error 字段时信息为前缀加错误码与说明，否则退回摘要格式")
        void tokenEndpointRejected_describesOAuthError(String body, String expectedMessage) {
            StubService service = new StubService();
            HttpClientErrorException error = HttpClientErrorException.create(HttpStatus.BAD_REQUEST, "Bad Request",
                    HttpHeaders.EMPTY, body.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);

            SystemException e = assertThrows(SystemException.class, () -> service.executeTokenRequest("刷新失败", () -> {
                throw error;
            }));

            assertEquals(expectedMessage, e.getMessage());
            assertSame(error, e.getCause());
            assertEquals(ErrorCode.SYSTEM_ERROR.getCode(), e.getCode());
        }

        @Test
        @DisplayName("端点成功时返回请求结果")
        void tokenEndpointSucceeds_returnsResult() {
            assertEquals("{\"access_token\":\"a\"}", new StubService().executeTokenRequest("刷新失败", () -> "{\"access_token\":\"a\"}"));
        }

    }

    static Stream<Arguments> restClientFailures() {
        return Stream.of(
                Arguments.of("错误状态码", HttpClientErrorException.create(HttpStatus.BAD_GATEWAY, "Bad Gateway",
                        HttpHeaders.EMPTY, "upstream".getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8)),
                Arguments.of("传输失败", new ResourceAccessException("connection reset")));
    }

    @Nested
    @DisplayName("RestClient 构建")
    class RestClientBuilding {

        @Test
        @DisplayName("restClient 附带鉴权拦截器而 plainRestClient 不附带，两者都按 rateLimitQps 钩子限速")
        void restClient_appliesAuthInterceptorAndRateLimit() {
            ScriptedHttpBackend backend = new ScriptedHttpBackend().on("GET", API, "{}");
            StubService service = new StubService() {

                @Override
                protected ClientHttpRequestInterceptor authInterceptor() {
                    return (request, body, execution) -> {
                        request.getHeaders().set("X-Auth", "token-1");
                        return execution.execute(request, body);
                    };
                }

                @Override
                protected Double rateLimitQps() {
                    return 2.5D;
                }

            };
            install(service, backend);

            service.restClient().get().uri(API).retrieve().body(String.class);
            service.plainRestClient().get().uri(API).retrieve().body(String.class);

            List<ScriptedHttpBackend.Recorded> requests = backend.requests();
            assertEquals(2, requests.size());
            assertEquals("token-1", requests.get(0).headers().getFirst("X-Auth"));
            assertFalse(requests.get(1).headers().containsHeader("X-Auth"));
            assertEquals(List.of(2.5D, 2.5D), backend.profiles().stream().map(profile -> profile.getRateLimitQps()).toList());
        }

        @Test
        @DisplayName("默认不附带鉴权拦截器且不限速")
        void restClient_defaultsToNoAuthAndNoRateLimit() {
            ScriptedHttpBackend backend = new ScriptedHttpBackend().on("GET", API, "{}");
            StubService service = new StubService();
            install(service, backend);

            service.restClient().get().uri(API).retrieve().body(String.class);

            assertEquals(1, backend.requests().size());
            assertEquals(0D, backend.profiles().get(0).getRateLimitQps());
        }

        private void install(StubService service, ScriptedHttpBackend backend) {
            NetworkProxyService networkProxyService = mock(NetworkProxyService.class);
            when(networkProxyService.resolveProxyConfig(null)).thenReturn(ProxyConfig.disabled());
            service.param = new RestClientParam();
            ReflectionTestUtils.setField(service, "networkProxyService", networkProxyService);
            ReflectionTestUtils.setField(service, "restClientManager", backend.restClientManagerApplyingCustomizers());
        }

    }

    /**
     * 仅用于测试的 OAuth 存储源 stub，业务方法均为空实现。
     */
    static class StubService extends AbstractOAuthRestClientService<RestClientParam> {

        @Override
        public void init() { }

        @Override
        public void refreshAccessToken() { }

        @Override
        public StorageSourceMetadata getStorageSourceMetadata() {
            return new StorageSourceMetadata();
        }

        @Override
        public StorageTypeEnum getStorageTypeEnum() {
            return StorageTypeEnum.ONE_DRIVE;
        }

        @Override
        public List<FileItemResult> fileList(String folderPath) {
            return List.of();
        }

        @Override
        public FileItemResult getFileItem(String pathAndName) {
            return null;
        }

        @Override
        public boolean newFolder(String path, String name) {
            return false;
        }

        @Override
        public boolean deleteFile(String path, String name) {
            return false;
        }

        @Override
        public boolean deleteFolder(String path, String name) {
            return false;
        }

        @Override
        public boolean copyFile(String path, String name, String targetPath, String targetName) {
            return false;
        }

        @Override
        public boolean copyFolder(String path, String name, String targetPath, String targetName) {
            return false;
        }

        @Override
        public boolean moveFile(String path, String name, String targetPath, String targetName) {
            return false;
        }

        @Override
        public boolean moveFolder(String path, String name, String targetPath, String targetName) {
            return false;
        }

        @Override
        public boolean renameFile(String path, String name, String newName) {
            return false;
        }

        @Override
        public boolean renameFolder(String path, String name, String newName) {
            return false;
        }

        @Override
        public String getUploadUrl(String path, String name, Long size) {
            return null;
        }

        @Override
        public void uploadFile(String pathAndName, InputStream inputStream, Long size) { }

        @Override
        public ResponseEntity<org.springframework.core.io.Resource> downloadToStream(String pathAndName) {
            return null;
        }

    }

}