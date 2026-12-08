package im.zhaojun.zfile.module.storage.service.impl;

import tools.jackson.databind.JsonNode;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.net.rest.manager.RestClientHandle;
import im.zhaojun.zfile.core.util.Lazy;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.storage.context.StorageContextFlag;
import im.zhaojun.zfile.module.storage.model.bo.RefreshTokenCacheBO;
import im.zhaojun.zfile.module.storage.model.dto.RefreshTokenInfoDTO;
import im.zhaojun.zfile.module.storage.model.param.OneDriveParam;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

@DisplayName("OneDrive 存储服务")
class OneDriveServiceImplTest {

    private OneDriveServiceImpl service;

    private RestClient.ResponseSpec responseSpec;

    private StorageContextFlag.Scope storageRootScope;

    @BeforeEach
    void setUp() {
        int storageId = 911503;
        OneDriveParam param = new OneDriveParam();
        ReflectionTestUtils.setField(param, "basePath", "/");

        service = new OneDriveServiceImpl();
        service.param = param;
        ReflectionTestUtils.setField(service, "storageId", storageId);
        storageRootScope = StorageContextFlag.ROOT_IO.enter();

        int farFutureEpochSec = (int) (System.currentTimeMillis() / 1000L + 86400L);
        RefreshTokenInfoDTO token = RefreshTokenInfoDTO.success("access-token", "refresh-token", farFutureEpochSec);
        RefreshTokenCacheBO.putRefreshTokenInfo(storageId, RefreshTokenCacheBO.RefreshTokenInfo.success(token));

        RestClient restClient = mock(RestClient.class);
        RestClient.RequestHeadersUriSpec<?> uriSpec = mock(RestClient.RequestHeadersUriSpec.class);
        RestClient.RequestHeadersSpec<?> headersSpec = mock(RestClient.RequestHeadersSpec.class);
        responseSpec = mock(RestClient.ResponseSpec.class);
        doReturn(uriSpec).when(restClient).get();
        doReturn(headersSpec).when(uriSpec).uri(anyString(), any(Object[].class));
        doReturn(headersSpec).when(headersSpec).headers(any());
        doReturn(responseSpec).when(headersSpec).retrieve();

        RestClientHandle handle = mock(RestClientHandle.class);
        doReturn(restClient).when(handle).getRestClient();
        ReflectionTestUtils.setField(service, "restClientHandle", new Lazy<>(() -> handle));
    }

    @AfterEach
    void tearDown() {
        storageRootScope.close();
    }

    @Test
    @DisplayName("列出不存在的目录时转换为目录不存在业务异常")
    void fileList_folderNotFound_throwsFolderNotExist() {
        HttpClientErrorException notFound = HttpClientErrorException.create(HttpStatus.NOT_FOUND,
                "Not Found", HttpHeaders.EMPTY, "{}".getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
        org.mockito.Mockito.when(responseSpec.body(String.class)).thenThrow(notFound);

        assertThatThrownBy(() -> service.fileList("/未命名文件夹 2"))
                .isInstanceOfSatisfying(BizException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.BIZ_FOLDER_NOT_EXIST.getCode()));
    }

    @ParameterizedTest
    @EnumSource(Operation.class)
    @DisplayName("重命名、移动和复制发送 JSON 请求")
    void operation_sendsJsonContentType(Operation operation) throws Exception {
        AtomicReference<OperationRequest> captured = configureOperationClient(
                operation == Operation.COPY ? HttpStatus.ACCEPTED : HttpStatus.OK, "{}");

        assertThat(perform(operation)).isTrue();

        OperationRequest request = captured.get();
        assertThat(request).isNotNull();
        assertThat(request.contentType()).isEqualTo(MediaType.APPLICATION_JSON);
        assertThat(request.method()).isEqualTo(operation == Operation.COPY ? HttpMethod.POST : HttpMethod.PATCH);
        assertThat(request.uri()).contains("/root:%2Fsource%2Fold.txt");
        assertThat(request.uri().endsWith("/copy")).isEqualTo(operation == Operation.COPY);
        JsonNode body = JsonUtil.parseNode(request.body());
        assertThat(body.path("name").asText()).isEqualTo("new.txt");
        if (operation != Operation.RENAME) {
            assertThat(body.path("parentReference").path("id").asText()).isEqualTo("drive!target");
        }
    }

    @ParameterizedTest
    @EnumSource(Operation.class)
    @DisplayName("Microsoft Graph 拒绝重命名、移动和复制时返回失败")
    void operation_rejected_returnsFalse(Operation operation) {
        configureOperationClient(HttpStatus.BAD_REQUEST, "{\"error\":{\"code\":\"BadRequest\"}}");

        assertThat(perform(operation)).isFalse();
    }

    private AtomicReference<OperationRequest> configureOperationClient(HttpStatus status, String errorBody) {
        AtomicReference<OperationRequest> captured = new AtomicReference<>();
        RestClient restClient = RestClient.builder().requestInterceptor((request, body, execution) -> {
            if (request.getMethod() == HttpMethod.GET) {
                return new MockClientHttpResponse("{\"id\":\"drive!target\"}".getBytes(StandardCharsets.UTF_8), HttpStatus.OK);
            }
            captured.set(new OperationRequest(request.getMethod(), request.getURI().toString(),
                    request.getHeaders().getContentType(), new String(body, StandardCharsets.UTF_8)));
            return new MockClientHttpResponse(errorBody.getBytes(StandardCharsets.UTF_8), status);
        }).build();
        RestClientHandle handle = mock(RestClientHandle.class);
        doReturn(restClient).when(handle).getRestClient();
        ReflectionTestUtils.setField(service, "restClientHandle", new Lazy<>(() -> handle));
        return captured;
    }

    private boolean perform(Operation operation) {
        return switch (operation) {
            case RENAME -> service.renameFile("/source", "old.txt", "new.txt");
            case MOVE -> service.moveFile("/source", "old.txt", "/target", "new.txt");
            case COPY -> service.copyFile("/source", "old.txt", "/target", "new.txt");
        };
    }

    private enum Operation {

        RENAME,

        MOVE,

        COPY

    }

    private record OperationRequest(HttpMethod method, String uri, MediaType contentType, String body) {
    }

}