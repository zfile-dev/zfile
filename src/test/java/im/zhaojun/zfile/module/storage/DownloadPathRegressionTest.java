package im.zhaojun.zfile.module.storage;

import im.zhaojun.zfile.core.exception.status.NotFoundAccessException;
import im.zhaojun.zfile.core.util.Lazy;
import im.zhaojun.zfile.core.net.rest.manager.RestClientHandle;
import im.zhaojun.zfile.module.share.context.ShareAccessContext;
import im.zhaojun.zfile.module.storage.model.bo.RefreshTokenCacheBO;
import im.zhaojun.zfile.module.storage.model.dto.RefreshTokenInfoDTO;
import im.zhaojun.zfile.module.storage.model.param.OneDriveParam;
import im.zhaojun.zfile.module.storage.service.impl.OneDriveServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.client.RestClient;

import java.lang.reflect.Field;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 下载绝对路径不得重复拼接用户根目录的契约测试。
 *
 * <p>场景：{@code param.basePath="/base"}、{@code getCurrentUserBasePath()="/test"}（经分享访问上下文设置，模拟访问者非
 * {@code /} 用户根目录 / 分享访问者）、入参为已含 sharePath 的绝对路径 {@code /folder1/a.txt}。
 * 契约要求 {@code getDownloadUrl} 走「绝对入参」语义：最终落到存储后端的路径必须是
 * {@code /base/folder1/a.txt}，<b>不得</b>含被二次拼接的 {@code /test}。</p>
 *
 * <p>通过 Graph API URI 中的路径验证 OneDrive 的绝对路径语义。</p>
 */
@DisplayName("下载路径契约回归（层2）")
class DownloadPathRegressionTest {

    @BeforeEach
    void enterShareWithUserRoot() {
        ShareAccessContext.setShareAccess("download-path-regression", USER_ROOT, 1);
    }

    @AfterEach
    void clearShareAccess() {
        ShareAccessContext.clear();
    }

    private static final String BASE_PATH = "/base";

    private static final String USER_ROOT = "/test";

    private static final String INPUT = "/folder1/a.txt";

    private static final String EXPECTED = "/base/folder1/a.txt";

    @Nested
    @DisplayName("OneDrive")
    class OneDrive {

        @Test
        @DisplayName("getDownloadUrl 绝对入参不再二次拼接用户根目录")
        void getDownloadUrl_absoluteInput_doesNotReConcatUserBasePath() throws Exception {
            int storageId = 911502;

            OneDriveParam param = new OneDriveParam();
            setFieldInHierarchy(param, "basePath", BASE_PATH);
            setFieldInHierarchy(param, "enableProxyDownload", false);

            OneDriveServiceImpl service = new OneDriveServiceImpl();
            setFieldInHierarchy(service, "param", param);
            setFieldInHierarchy(service, "storageId", storageId);
            setFieldInHierarchy(service, "name", "onedrive-regression");

            // 预置 token 缓存：checkExpiredAndGetAccessToken 命中未过期缓存即不走网络。
            int farFutureEpochSec = (int) (System.currentTimeMillis() / 1000L + 86400L);
            RefreshTokenInfoDTO dto = RefreshTokenInfoDTO.success("access-token", "refresh-token", farFutureEpochSec);
            RefreshTokenCacheBO.putRefreshTokenInfo(storageId, RefreshTokenCacheBO.RefreshTokenInfo.success(dto));

            // 显式逐级 mock RestClient fluent 链（RETURNS_DEEP_STUBS 对自引用泛型
            // RequestHeadersSpec#headers 会返回 null 且非确定性）。.body() 返回 null →
            // getFileOriginInfo 返回 null → getOriginFileItem null → getDownloadUrl 抛 NotFoundAccessException。
            RestClient restClient = mock(RestClient.class);
            RestClient.RequestHeadersUriSpec<?> uriSpec = mock(RestClient.RequestHeadersUriSpec.class);
            RestClient.RequestHeadersSpec<?> headersSpec = mock(RestClient.RequestHeadersSpec.class);
            RestClient.ResponseSpec responseSpec = mock(RestClient.ResponseSpec.class);
            doReturn(uriSpec).when(restClient).get();
            doReturn(headersSpec).when(uriSpec).uri(anyString(), any(Object[].class));
            doReturn(headersSpec).when(headersSpec).headers(any());
            doReturn(responseSpec).when(headersSpec).retrieve();
            doReturn(null).when(responseSpec).body(String.class);

            RestClientHandle handle = mock(RestClientHandle.class);
            when(handle.getRestClient()).thenReturn(restClient);
            setFieldInHierarchy(service, "restClientHandle", new Lazy<>(() -> handle));

            assertThatThrownBy(() -> service.getDownloadUrl(INPUT))
                    .isInstanceOf(NotFoundAccessException.class);

            // .uri(uriTemplate, graphEndPoint, type, fullPath) 的可变参 = [endPoint, type, fullPath]
            ArgumentCaptor<Object[]> uriVars = ArgumentCaptor.forClass(Object[].class);
            verify(uriSpec).uri(anyString(), uriVars.capture());
            Object[] vars = uriVars.getValue();
            assertThat(vars).hasSize(3);
            assertThat(vars[2])
                    .isEqualTo(EXPECTED);
            assertThat(String.valueOf(vars[2])).doesNotContain(USER_ROOT);
        }

    }

    /**
     * 反射设置字段，沿父类链查找（被测字段多声明在抽象基类 / param 基类中）.
     *
     * @param   target
     *          目标对象
     * @param   fieldName
     *          字段名
     * @param   value
     *          要设置的值
     */
    private static void setFieldInHierarchy(Object target, String fieldName, Object value) throws IllegalAccessException {
        Class<?> current = target.getClass();
        while (current != null) {
            try {
                Field field = current.getDeclaredField(fieldName);
                field.setAccessible(true);
                field.set(target, value);
                return;
            } catch (NoSuchFieldException e) {
                current = current.getSuperclass();
            }
        }
        throw new AssertionError("字段不存在: " + fieldName + " (from " + target.getClass() + ")");
    }

}