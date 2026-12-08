package im.zhaojun.zfile.module.link.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.biz.StorageSourceFileForbiddenAccessBizException;
import im.zhaojun.zfile.core.exception.status.ForbiddenAccessException;
import im.zhaojun.zfile.core.exception.status.NotFoundAccessException;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.filter.service.FilterConfigService;
import im.zhaojun.zfile.module.link.model.entity.ShortLink;
import im.zhaojun.zfile.module.storage.extension.FileAccessRules;
import im.zhaojun.zfile.testutil.StorageSourceContextTestSupport;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;

import java.util.Date;
import im.zhaojun.zfile.core.exception.biz.FilePathSecurityBizException;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.ErrorPageBizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.module.log.event.DownloadLogEvent;
import im.zhaojun.zfile.module.log.model.entity.DownloadLog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * {@link LinkDownloadService} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("LinkDownloadService 单元测试")
class LinkDownloadServiceTest {

    @Mock
    private StorageSourceService storageSourceService;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private ShortLinkService shortLinkService;

    @Mock
    private FilterConfigService filterConfigService;

    @Mock
    private FileAccessRules fileAccessRules;

    @InjectMocks
    private LinkDownloadService linkDownloadService;

    @AfterEach
    void tearDown() {
        StorageSourceContextTestSupport.clear();
    }

    @Nested
    @DisplayName("handleShortLink")
    class HandlerShortLinkTest {

        @Test
        @DisplayName("已创建的短链在文件禁止操作后拒绝下载")
        void handleShortLink_restrictedFile_shouldReject() throws Exception {
            ShortLink shortLink = new ShortLink();
            shortLink.setStorageId(1);
            shortLink.setUserId(7);
            shortLink.setUrl("/private/a.txt");
            when(systemConfigService.getSystemConfig()).thenReturn(createSystemConfig(true));
            when(shortLinkService.findByKey("short1")).thenReturn(shortLink);
            when(storageSourceService.findStorageKeyById(1)).thenReturn("local");
            doThrow(new StorageSourceFileForbiddenAccessBizException(1, "/private/a.txt"))
                    .when(fileAccessRules).requireOperationAllowed(
                            7, 1, "/private/a.txt", FileTypeEnum.FILE);

            assertThrows(StorageSourceFileForbiddenAccessBizException.class,
                    () -> linkDownloadService.handleShortLink("short1"));
        }

        @Test
        @DisplayName("系统禁用短链时应抛出禁止访问异常")
        void handleShortLink_notAllowed_shouldThrowForbiddenAccessException() {
            when(systemConfigService.getSystemConfig()).thenReturn(createSystemConfig(false));

            ForbiddenAccessException exception = assertThrows(ForbiddenAccessException.class,
                    () -> linkDownloadService.handleShortLink("short1"));

            assertEquals(ErrorCode.BIZ_SHORT_LINK_NOT_ALLOWED.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("短链不存在时应抛出未找到异常")
        void handleShortLink_notFound_shouldThrowNotFoundAccessException() {
            when(systemConfigService.getSystemConfig()).thenReturn(createSystemConfig(true));
            when(shortLinkService.findByKey("missing")).thenReturn(null);

            NotFoundAccessException exception = assertThrows(NotFoundAccessException.class,
                    () -> linkDownloadService.handleShortLink("missing"));

            assertEquals(ErrorCode.BIZ_SHORT_LINK_NOT_FOUND.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("短链过期时拒绝下载，过期短链删除后同一 key 按不存在处理")
        void handleShortLink_expired_shouldFollowCurrentShortLinkRecord() {
            ShortLink shortLink = new ShortLink();
            shortLink.setShortKey("expired-key");
            shortLink.setExpireDate(new Date(System.currentTimeMillis() - 60_000));

            when(systemConfigService.getSystemConfig()).thenReturn(createSystemConfig(true));
            when(shortLinkService.findByKey("expired-key")).thenReturn(shortLink, (ShortLink) null);

            ForbiddenAccessException expired = assertThrows(ForbiddenAccessException.class,
                    () -> linkDownloadService.handleShortLink("expired-key"));
            NotFoundAccessException deleted = assertThrows(NotFoundAccessException.class,
                    () -> linkDownloadService.handleShortLink("expired-key"));

            assertEquals(ErrorCode.BIZ_SHORT_LINK_EXPIRED.getCode(), expired.getCode());
            assertEquals(ErrorCode.BIZ_SHORT_LINK_NOT_FOUND.getCode(), deleted.getCode());
        }

        @Test
        @DisplayName("命中过滤规则时返回 forbidden 重定向")
        void handleShortLink_filteredFile_shouldRedirectForbidden() throws Exception {
            StorageSourceContextTestSupport.register("local", 1, mock(AbstractBaseFileService.class));
            ShortLink shortLink = new ShortLink();
            shortLink.setStorageId(1);
            shortLink.setShortKey("short1");
            shortLink.setUrl("/docs/blocked.txt");
            StorageSource storageSource = new StorageSource();
            storageSource.setId(1);
            storageSource.setEnable(true);

            when(systemConfigService.getSystemConfig()).thenReturn(createSystemConfig(true));
            when(shortLinkService.findByKey("short1")).thenReturn(shortLink);
            when(storageSourceService.findStorageKeyById(1)).thenReturn("local");
            when(storageSourceService.findByStorageKey("local")).thenReturn(storageSource);
            when(filterConfigService.checkFileIsDisableDownload(1, "/docs/blocked.txt")).thenReturn(true);
            when(systemConfigService.getForbiddenUrl()).thenReturn("/forbidden");

            ResponseEntity<?> response = linkDownloadService.handleShortLink("short1");

            assertEquals(302, response.getStatusCode().value());
            assertEquals("/forbidden", response.getHeaders().getFirst(HttpHeaders.LOCATION));
        }

    }

    @Nested
    @DisplayName("handleDirectLink")
    class HandlerDirectLinkTest {

        @Test
        @DisplayName("系统禁用直链时抛出禁止访问异常")
        void handleDirectLink_notAllowed_shouldThrowForbiddenAccessException() {
            SystemConfigDTO systemConfigDTO = new SystemConfigDTO();
            systemConfigDTO.setShowPathLink(false);
            when(systemConfigService.getSystemConfig()).thenReturn(systemConfigDTO);

            ForbiddenAccessException exception = assertThrows(ForbiddenAccessException.class,
                    () -> linkDownloadService.handleDirectLink("local", "/docs/a.txt"));

            assertEquals(ErrorCode.BIZ_DIRECT_LINK_NOT_ALLOWED.getCode(), exception.getCode());
        }

    }

    private SystemConfigDTO createSystemConfig(boolean showShortLink) {
        SystemConfigDTO systemConfigDTO = new SystemConfigDTO();
        systemConfigDTO.setShowShortLink(showShortLink);
        return systemConfigDTO;
    }

    @Nested
    @DisplayName("下载分支")
    class DownloadTest {

        private static final String KEY = "local";

        @Mock
        private AbstractBaseFileService<?> fileService;

        private SystemConfigDTO config;

        private MockHttpServletResponse servletResponse;

        @BeforeEach
        void setUp() {
            config = new SystemConfigDTO();
            config.setShowPathLink(true);
            config.setShowShortLink(true);
            servletResponse = new MockHttpServletResponse();
            RequestContextHolder.setRequestAttributes(
                    new ServletRequestAttributes(new MockHttpServletRequest(), servletResponse));
        }

        @AfterEach
        void tearDown() {
            RequestContextHolder.resetRequestAttributes();
        }

        private void registerEnabledStorage() {
            StorageSourceContextTestSupport.register(KEY, 1, fileService);
            StorageSource source = new StorageSource();
            source.setId(1);
            source.setEnable(true);
            when(storageSourceService.findByStorageKey(KEY)).thenReturn(source);
        }

        private ShortLink shortLink(Date expire) {
            ShortLink link = new ShortLink();
            link.setStorageId(1);
            link.setUserId(3);
            link.setShortKey("sk");
            link.setUrl("/a/b.txt");
            link.setExpireDate(expire);
            return link;
        }

        private void stubShortLinkLookup() {
            when(shortLinkService.findByKey("sk")).thenReturn(shortLink(null));
            when(storageSourceService.findStorageKeyById(1)).thenReturn(KEY);
        }

        @ParameterizedTest
        @ValueSource(strings = {"/../secret.txt", "/a/../../etc/passwd", "/%2e%2e/secret.txt", "/%252e%252e/secret.txt",
                "\\..\\secret.txt"})
        @DisplayName("直链路径含路径穿越时拒绝，不访问存储源")
        void handleDirectLink_pathTraversal_shouldReject(String path) {
            when(systemConfigService.getSystemConfig()).thenReturn(config);

            assertThrows(FilePathSecurityBizException.class, () -> linkDownloadService.handleDirectLink(KEY, path));

            verifyNoInteractions(storageSourceService, eventPublisher);
        }

        @ParameterizedTest
        @ValueSource(strings = {"/../secret.txt", "/a/../../etc/passwd", "/%2e%2e/secret.txt", "/%252e%252e/secret.txt",
                "\\..\\secret.txt"})
        @DisplayName("历史短链保存的目标含路径穿越时拒绝，不访问存储源")
        void handleShortLink_storedTraversal_shouldReject(String path) {
            when(systemConfigService.getSystemConfig()).thenReturn(config);
            ShortLink link = shortLink(null);
            link.setUrl(path);
            when(shortLinkService.findByKey("sk")).thenReturn(link);
            when(storageSourceService.findStorageKeyById(1)).thenReturn(KEY);

            assertThrows(FilePathSecurityBizException.class, () -> linkDownloadService.handleShortLink("sk"));

            verify(storageSourceService, never()).findByStorageKey(KEY);
            verifyNoInteractions(fileService, eventPublisher);
        }

        @Test
        @DisplayName("存储源未注册时返回错误页异常并带上存储源 key 与文件路径")
        void handleDirectLink_unknownStorage_shouldThrowErrorPage() {
            when(systemConfigService.getSystemConfig()).thenReturn(config);

            ErrorPageBizException ex = assertThrows(ErrorPageBizException.class,
                    () -> linkDownloadService.handleDirectLink("nope", "/a.txt"));

            assertTrue(ex.getMessage().contains("nope"));
            assertTrue(ex.getMessage().contains("/a.txt"));
        }

        @Test
        @DisplayName("短链下载在错误信息中使用短链 key 而不暴露文件路径")
        void handleShortLink_unknownStorage_shouldMentionShortKeyOnly() throws Exception {
            when(systemConfigService.getSystemConfig()).thenReturn(config);
            stubShortLinkLookup();

            ErrorPageBizException ex = assertThrows(ErrorPageBizException.class, () -> linkDownloadService.handleShortLink("sk"));

            assertTrue(ex.getMessage().contains("sk"));
            assertFalse(ex.getMessage().contains("/a/b.txt"));
        }

        @Test
        @DisplayName("存储源未启用时拒绝下载且不取下载地址")
        void handleDirectLink_disabledStorage_shouldThrow() {
            when(systemConfigService.getSystemConfig()).thenReturn(config);
            StorageSourceContextTestSupport.register(KEY, 1, fileService);
            StorageSource source = new StorageSource();
            source.setId(1);
            source.setEnable(false);
            when(storageSourceService.findByStorageKey(KEY)).thenReturn(source);

            ErrorPageBizException ex = assertThrows(ErrorPageBizException.class,
                    () -> linkDownloadService.handleDirectLink(KEY, "/a.txt"));

            assertTrue(ex.getMessage().contains("未启用"));
            verifyNoInteractions(fileService);
        }

        @Test
        @DisplayName("取下载地址时资源不存在，原样抛出未找到异常")
        void handleDirectLink_downloadUrlNotFound_shouldPropagateNotFound() throws Exception {
            when(systemConfigService.getSystemConfig()).thenReturn(config);
            registerEnabledStorage();
            NotFoundAccessException notFound = new NotFoundAccessException(ErrorCode.BIZ_FILE_NOT_EXIST);
            when(fileService.getDownloadUrl("/a.txt")).thenThrow(notFound);

            assertSame(notFound, assertThrows(NotFoundAccessException.class,
                    () -> linkDownloadService.handleDirectLink(KEY, "/a.txt")));
        }

        @Test
        @DisplayName("取下载地址失败时包装为错误页异常并保留原始原因")
        void handleDirectLink_downloadUrlFails_shouldWrapWithCause() throws Exception {
            when(systemConfigService.getSystemConfig()).thenReturn(config);
            registerEnabledStorage();
            IllegalStateException cause = new IllegalStateException("boom");
            when(fileService.getDownloadUrl("/a.txt")).thenThrow(cause);

            ErrorPageBizException ex = assertThrows(ErrorPageBizException.class,
                    () -> linkDownloadService.handleDirectLink(KEY, "/a.txt"));

            assertSame(cause, ex.getCause());
        }

        @Test
        @DisplayName("取下载地址时的业务异常包装为错误页异常，保留原错误码和状态码")
        void handleDirectLink_downloadUrlBizException_shouldKeepCodeAndStatus() throws Exception {
            when(systemConfigService.getSystemConfig()).thenReturn(config);
            registerEnabledStorage();
            BizException cause = new BizException(ErrorCode.BIZ_UNSUPPORTED_PROXY_DOWNLOAD);
            when(fileService.getDownloadUrl("/a.txt")).thenThrow(cause);

            ErrorPageBizException ex = assertThrows(ErrorPageBizException.class,
                    () -> linkDownloadService.handleDirectLink(KEY, "/a.txt"));

            assertEquals(cause.getCode(), ex.getCode());
            assertEquals(cause.getHttpStatus(), ex.getHttpStatus());
            assertSame(cause, ex.getCause());
        }

        @Test
        @DisplayName("下载地址为空时拒绝")
        void handleDirectLink_emptyUrl_shouldThrow() throws Exception {
            when(systemConfigService.getSystemConfig()).thenReturn(config);
            registerEnabledStorage();
            when(fileService.getDownloadUrl("/a.txt")).thenReturn("");

            ErrorPageBizException ex = assertThrows(ErrorPageBizException.class,
                    () -> linkDownloadService.handleDirectLink(KEY, "/a.txt"));

            assertTrue(ex.getMessage().contains("为空"));
            verify(eventPublisher, never()).publishEvent(any(Object.class));
        }

        @Test
        @DisplayName("直链下载返回禁止缓存的 302 并记录直链下载日志")
        void handleDirectLink_success_shouldRedirectAndPublishLog() throws Exception {
            config.setRecordDirectLinkDownloadLog(true);
            config.setRecordShortLinkDownloadLog(false);
            when(systemConfigService.getSystemConfig()).thenReturn(config);
            when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("https://zfile.example.com");
            registerEnabledStorage();
            when(fileService.getDownloadUrl("/a.txt")).thenReturn("https://cdn.example.com/a.txt?sig=1");

            ResponseEntity<?> response = linkDownloadService.handleDirectLink(KEY, "/a.txt");

            assertEquals(302, response.getStatusCode().value());
            assertEquals("https://cdn.example.com/a.txt?sig=1", response.getHeaders().getFirst(HttpHeaders.LOCATION));
            assertEquals("no-cache, no-store, must-revalidate, private",
                    response.getHeaders().getFirst(HttpHeaders.CACHE_CONTROL));
            ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
            verify(eventPublisher).publishEvent(captor.capture());
            DownloadLog logged = assertInstanceOf(DownloadLogEvent.class, captor.getValue()).getDownloadLog();
            assertEquals(DownloadLog.DOWNLOAD_TYPE_DIRECT_LINK, logged.getDownloadType());
            assertEquals("/a.txt", logged.getPath());
            assertEquals(KEY, logged.getStorageKey());
            assertNull(logged.getShortKey());
        }

        @ParameterizedTest(name = "直链记录开关={0}，短链记录开关={1}，直链下载是否记录={2}")
        @CsvSource({"true,false,true", "false,true,false", "null,true,false"})
        @DisplayName("直链下载只受直链日志开关控制")
        void handleDirectLink_logSwitch(String direct, String shortLink, boolean expectLog) throws Exception {
            config.setRecordDirectLinkDownloadLog(parse(direct));
            config.setRecordShortLinkDownloadLog(parse(shortLink));
            when(systemConfigService.getSystemConfig()).thenReturn(config);
            when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("https://zfile.example.com");
            registerEnabledStorage();
            when(fileService.getDownloadUrl("/a.txt")).thenReturn("https://cdn.example.com/a.txt");

            linkDownloadService.handleDirectLink(KEY, "/a.txt");

            verify(eventPublisher, times(expectLog ? 1 : 0)).publishEvent(any(Object.class));
        }

        @ParameterizedTest(name = "直链记录开关={0}，短链记录开关={1}，短链下载是否记录={2}")
        @CsvSource({"false,true,true", "true,false,false", "true,null,false"})
        @DisplayName("短链下载只受短链日志开关控制，并记录短链 key")
        void handleShortLink_logSwitch(String direct, String shortLink, boolean expectLog) throws Exception {
            config.setRecordDirectLinkDownloadLog(parse(direct));
            config.setRecordShortLinkDownloadLog(parse(shortLink));
            when(systemConfigService.getSystemConfig()).thenReturn(config);
            when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("https://zfile.example.com");
            stubShortLinkLookup();
            registerEnabledStorage();
            when(fileService.getDownloadUrl("/a/b.txt")).thenReturn("https://cdn.example.com/b.txt");

            ResponseEntity<?> response = linkDownloadService.handleShortLink("sk");

            assertEquals("https://cdn.example.com/b.txt", response.getHeaders().getFirst(HttpHeaders.LOCATION));
            ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
            verify(eventPublisher, times(expectLog ? 1 : 0)).publishEvent(captor.capture());
            if (expectLog) {
                DownloadLog logged = ((DownloadLogEvent) captor.getValue()).getDownloadLog();
                assertEquals(DownloadLog.DOWNLOAD_TYPE_SHORT_LINK, logged.getDownloadType());
                assertEquals("sk", logged.getShortKey());
                assertEquals("/a/b.txt", logged.getPath());
            }
        }

        @Test
        @DisplayName("下载地址是本服务代理路径时内部转发并追加日志已记录标记")
        void handleDirectLink_proxyPath_shouldForwardWithLoggedMarker() throws Exception {
            config.setRecordDirectLinkDownloadLog(true);
            when(systemConfigService.getSystemConfig()).thenReturn(config);
            when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("https://zfile.example.com");
            registerEnabledStorage();
            when(fileService.getDownloadUrl("/a.txt")).thenReturn("/pd/local/a.txt?token=1");
            ResponseEntity<?> response = linkDownloadService.handleDirectLink(KEY, "/a.txt");

            assertNull(response);
            assertEquals("/pd/local/a.txt?token=1&_logged=1", servletResponse.getForwardedUrl());
            verify(eventPublisher).publishEvent(any(Object.class));
        }

        @Test
        @DisplayName("内部转发失败时包装为系统异常")
        void handleDirectLink_forwardFails_shouldThrowSystemException() throws Exception {
            when(systemConfigService.getSystemConfig()).thenReturn(config);
            when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("https://zfile.example.com");
            registerEnabledStorage();
            when(fileService.getDownloadUrl("/a.txt")).thenReturn("/pd/local/a.txt");
            servletResponse.setCommitted(true);

            assertThrows(SystemException.class, () -> linkDownloadService.handleDirectLink(KEY, "/a.txt"));
        }

        private static Boolean parse(String value) {
            return "null".equals(value) ? null : Boolean.valueOf(value);
        }

    }

}