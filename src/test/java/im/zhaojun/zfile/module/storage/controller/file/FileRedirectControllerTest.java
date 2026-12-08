package im.zhaojun.zfile.module.storage.controller.file;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.filter.service.FilterConfigService;
import im.zhaojun.zfile.module.storage.extension.FileAccessRules;
import im.zhaojun.zfile.module.storage.model.bo.FileRedirectSignPayload;
import im.zhaojun.zfile.module.storage.service.FileUrlRedirectHelper;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.query.StorageSourceResolver;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.HandlerMapping;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.when;

/**
 * {@link FileRedirectController} 控制器测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("FileRedirectController 控制器测试")
class FileRedirectControllerTest {

    @Mock
    private FilterConfigService filterConfigService;

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private FileUrlRedirectHelper fileUrlRedirectHelper;

    @Mock
    private StorageSourceResolver storageSourceResolver;

    @Mock
    private FileAccessRules fileAccessRules;

    @Mock
    private AbstractBaseFileService<?> fileService;

    @InjectMocks
    private FileRedirectController controller;

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Nested
    @DisplayName("redirect")
    class RedirectTest {

        @ParameterizedTest
        @ValueSource(booleans = {false, true})
        @DisplayName("规则未生效时允许已验证的旧签名，生效后拒绝缺少用户身份的签名")
        void redirect_legacySignature_followsEnforcement(boolean enforced) throws Exception {
            MockHttpServletRequest request = createRequest("ok");
            MockHttpServletResponse response = new MockHttpServletResponse();
            FileRedirectSignPayload payload = createPayload();
            payload.setUserId(null);
            when(fileUrlRedirectHelper.validateAndGetPayload("local", "/docs/a.txt", "ok")).thenReturn(payload);
            doReturn(fileService).when(storageSourceResolver).getByStorageKey("local");
            when(fileService.getStorageId()).thenReturn(1);
            when(fileAccessRules.isEnforced()).thenReturn(enforced);
            if (!enforced) {
                when(fileService.getDownloadUrl("/docs/a.txt")).thenReturn("https://download.example/a.txt");
                when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("https://zfile.example");
            }

            controller.redirect("local", request, response);

            assertEquals(enforced ? HttpServletResponse.SC_FORBIDDEN : HttpServletResponse.SC_FOUND, response.getStatus());
            verify(fileAccessRules, never()).isDownloadAllowed(null, 1, "/docs/a.txt");
        }

        @Test
        @DisplayName("规则生效后拒绝已隐藏文件的下载")
        void redirect_enforcedHiddenFile_forbidsDownload() throws Exception {
            MockHttpServletRequest request = createRequest("ok");
            MockHttpServletResponse response = new MockHttpServletResponse();
            when(fileUrlRedirectHelper.validateAndGetPayload("local", "/docs/a.txt", "ok")).thenReturn(createPayload());
            doReturn(fileService).when(storageSourceResolver).getByStorageKey("local");
            when(fileService.getStorageId()).thenReturn(1);
            when(fileAccessRules.isEnforced()).thenReturn(true);
            when(fileAccessRules.isDownloadAllowed(7, 1, "/docs/a.txt")).thenReturn(false);

            controller.redirect("local", request, response);

            assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
            verify(fileService, never()).getDownloadUrl("/docs/a.txt");
        }

        @Test
        @DisplayName("签名无效时应返回 403")
        void redirect_invalidSign_shouldForbidden() throws Exception {
            MockHttpServletRequest request = createRequest("bad");
            MockHttpServletResponse response = new MockHttpServletResponse();
            when(fileUrlRedirectHelper.validateAndGetPayload("local", "/docs/a.txt", "bad")).thenReturn(null);

            controller.redirect("local", request, response);

            assertEquals(HttpServletResponse.SC_FORBIDDEN, response.getStatus());
        }

        @Test
        @DisplayName("存储源不存在时应返回 404")
        void redirect_storageMissing_shouldNotFound() throws Exception {
            MockHttpServletRequest request = createRequest("ok");
            MockHttpServletResponse response = new MockHttpServletResponse();
            when(fileUrlRedirectHelper.validateAndGetPayload("local", "/docs/a.txt", "ok"))
                    .thenReturn(createPayload());
            when(storageSourceResolver.getByStorageKey("local")).thenReturn(null);

            controller.redirect("local", request, response);

            assertEquals(HttpServletResponse.SC_NOT_FOUND, response.getStatus());
        }

        @Test
        @DisplayName("文件被禁下且配置 forbiddenUrl 时应跳转到禁止页")
        void redirect_downloadForbiddenWithUrl_shouldRedirectForbiddenUrl() throws Exception {
            MockHttpServletRequest request = createRequest("ok");
            MockHttpServletResponse response = new MockHttpServletResponse();
            when(fileUrlRedirectHelper.validateAndGetPayload("local", "/docs/a.txt", "ok"))
                    .thenReturn(createPayload());
            doReturn(fileService).when(storageSourceResolver).getByStorageKey("local");
            when(fileService.getStorageId()).thenReturn(1);
            when(filterConfigService.checkFileIsDisableDownload(1, "/docs/a.txt")).thenReturn(true);
            when(systemConfigService.getForbiddenUrl()).thenReturn("https://example.com/403");

            controller.redirect("local", request, response);

            assertEquals(HttpServletResponse.SC_FOUND, response.getStatus());
            assertEquals("https://example.com/403", response.getHeader(HttpHeaders.LOCATION));
        }

        @Test
        @DisplayName("下载地址有效时应返回 no-cache 的 302")
        void redirect_validDownloadUrl_shouldRedirect() throws Exception {
            MockHttpServletRequest request = createRequest("ok");
            MockHttpServletResponse response = new MockHttpServletResponse();
            when(fileUrlRedirectHelper.validateAndGetPayload("local", "/docs/a.txt", "ok"))
                    .thenReturn(createPayload());
            doReturn(fileService).when(storageSourceResolver).getByStorageKey("local");
            when(fileService.getStorageId()).thenReturn(1);
            when(filterConfigService.checkFileIsDisableDownload(1, "/docs/a.txt")).thenReturn(false);
            when(fileService.getDownloadUrl("/docs/a.txt")).thenReturn("https://download.example/a.txt");
            when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("https://zfile.example");

            controller.redirect("local", request, response);

            assertEquals(HttpServletResponse.SC_FOUND, response.getStatus());
            assertEquals("https://download.example/a.txt", response.getHeader(HttpHeaders.LOCATION));
            assertEquals("no-cache, no-store, must-revalidate, private", response.getHeader(HttpHeaders.CACHE_CONTROL));
        }

        @Test
        @DisplayName("获取下载地址的业务异常保留原错误码和状态码")
        void redirect_downloadUrlBizException_shouldKeepCodeAndStatus() throws Exception {
            MockHttpServletRequest request = createRequest("ok");
            MockHttpServletResponse response = new MockHttpServletResponse();
            when(fileUrlRedirectHelper.validateAndGetPayload("local", "/docs/a.txt", "ok"))
                    .thenReturn(createPayload());
            doReturn(fileService).when(storageSourceResolver).getByStorageKey("local");
            when(fileService.getStorageId()).thenReturn(1);
            BizException cause = new BizException(ErrorCode.BIZ_UNSUPPORTED_PROXY_DOWNLOAD);
            when(fileService.getDownloadUrl("/docs/a.txt")).thenThrow(cause);

            BizException exception = assertThrows(BizException.class,
                    () -> controller.redirect("local", request, response));

            assertEquals(cause.getCode(), exception.getCode());
            assertEquals(cause.getHttpStatus(), exception.getHttpStatus());
            assertSame(cause, exception.getCause());
        }

        @Test
        @DisplayName("非法跳转协议应抛出业务异常")
        void redirect_invalidScheme_shouldThrowBizException() throws Exception {
            MockHttpServletRequest request = createRequest("ok");
            MockHttpServletResponse response = new MockHttpServletResponse();
            when(fileUrlRedirectHelper.validateAndGetPayload("local", "/docs/a.txt", "ok"))
                    .thenReturn(createPayload());
            doReturn(fileService).when(storageSourceResolver).getByStorageKey("local");
            when(fileService.getStorageId()).thenReturn(1);
            when(fileService.getDownloadUrl("/docs/a.txt")).thenReturn("ftp://download.example/a.txt");
            when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("https://zfile.example");

            BizException exception = assertThrows(BizException.class,
                    () -> controller.redirect("local", request, response));

            assertEquals("非法重定向协议: ftp", exception.getMessage());
        }

    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("有效签名的单次下载请求只允许转发到本站代理")
    void redirect_attachmentRequest_requiresLocalProxy(boolean local) throws Exception {
        MockHttpServletRequest request = createRequest("ok");
        request.setParameter("download", "true");
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(fileUrlRedirectHelper.validateAndGetPayload("local", "/docs/a.txt", "ok")).thenReturn(createPayload());
        doReturn(fileService).when(storageSourceResolver).getByStorageKey("local");
        when(fileService.getStorageId()).thenReturn(1);
        when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("https://zfile.example");
        when(fileService.getDownloadUrl("/docs/a.txt")).thenReturn(local
                ? "https://zfile.example/pd/local/docs/a.txt?signature=abc" : "https://external.example/a.txt");

        if (local) {
            controller.redirect("local", request, response);
            assertEquals("/pd/local/docs/a.txt?signature=abc&_logged=1", response.getForwardedUrl());
            assertEquals(Boolean.TRUE, request.getAttribute(im.zhaojun.zfile.core.util.RequestHolder.DOWNLOAD_ATTACHMENT_ATTRIBUTE));
        } else {
            BizException error = assertThrows(BizException.class, () -> controller.redirect("local", request, response));
            assertEquals(ErrorCode.BIZ_UNSUPPORTED_PROXY_DOWNLOAD.getCode(), error.getCode());
        }
    }

    private MockHttpServletRequest createRequest(String sign) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/file/redirect/local/docs/a.txt");
        request.setParameter("sign", sign);
        request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/api/file/redirect/{storageKey}/**");
        request.setAttribute(HandlerMapping.PATH_WITHIN_HANDLER_MAPPING_ATTRIBUTE, "/api/file/redirect/local/docs/a.txt");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        return request;
    }

    private FileRedirectSignPayload createPayload() {
        FileRedirectSignPayload payload = new FileRedirectSignPayload();
        payload.setVersion(3);
        payload.setUserId(7);
        payload.setStorageKey("local");
        payload.setFilePath("/docs/a.txt");
        payload.setEffectiveProxyLimitSpeed(0);
        return payload;
    }

}