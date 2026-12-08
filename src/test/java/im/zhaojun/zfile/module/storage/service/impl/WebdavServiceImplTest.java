package im.zhaojun.zfile.module.storage.service.impl;

import im.zhaojun.zfile.core.net.rest.throttle.UnlimitedTransferRateLimiter;
import im.zhaojun.zfile.module.storage.service.ActiveContentSecurityService;
import im.zhaojun.zfile.core.exception.biz.FilePathSecurityBizException;

import im.zhaojun.zfile.module.storage.support.webdav.CustomSardine;
import com.github.sardine.impl.SardineException;
import com.github.sardine.impl.io.ContentLengthInputStream;
import im.zhaojun.zfile.module.storage.model.enums.WebdavCopyFallbackLevel;
import im.zhaojun.zfile.module.storage.model.param.WebdavParam;
import im.zhaojun.zfile.module.storage.model.result.WebdavCopyCapabilityResult;
import im.zhaojun.zfile.module.storage.context.StorageContextFlag;
import im.zhaojun.zfile.testutil.SpringUtilTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.ThrowingConsumer;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("WebdavServiceImpl 单元测试")
class WebdavServiceImplTest {

    @Mock
    private CustomSardine sardine;

    private WebdavServiceImpl service;

    private WebdavParam param;

    private MockHttpServletResponse servletResponse;

    private Object previousBeanFactory;

    private StorageContextFlag.Scope storageRootScope;

    @BeforeEach
    void setUp() {
        previousBeanFactory = SpringUtilTestSupport.install(new UnlimitedTransferRateLimiter());

        service = new WebdavServiceImpl();
        storageRootScope = StorageContextFlag.ROOT_IO.enter();
        param = new WebdavParam();
        ReflectionTestUtils.setField(param, "url", "http://webdav.example");
        ReflectionTestUtils.setField(param, "basePath", "/base");
        ReflectionTestUtils.setField(service, "param", param);
        ReflectionTestUtils.setField(service, "sardine", sardine);
        ReflectionTestUtils.setField(service, "activeContentSecurityService", new ActiveContentSecurityService());

        MockHttpServletRequest servletRequest = new MockHttpServletRequest();
        servletResponse = new MockHttpServletResponse();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(servletRequest, servletResponse));
    }

    @AfterEach
    void tearDown() {
        SpringUtilTestSupport.restore(previousBeanFactory);
        RequestContextHolder.resetRequestAttributes();
        storageRootScope.close();
    }

    @Nested
    @DisplayName("downloadToStream")
    class DownloadToStream {

        @Test
        @DisplayName("内部消费可读文件流且不直接写 Servlet 响应")
        void consumeDownloadStream_fileExists_consumesResourceWithoutWritingServletResponse() throws Exception {
            byte[] content = "webdav-content".getBytes(StandardCharsets.UTF_8);
            when(sardine.get("http://webdav.example/base/docs/a.docx"))
                    .thenReturn(new ContentLengthInputStream(new ByteArrayInputStream(content), (long) content.length));
            AtomicReference<byte[]> consumedContent = new AtomicReference<>();

            service.consumeDownloadStream("/docs/a.docx", inputStream -> consumedContent.set(inputStream.readAllBytes()));

            assertEquals(0, servletResponse.getContentAsByteArray().length);
            assertArrayEquals(content, consumedContent.get());
            verify(sardine).get("http://webdav.example/base/docs/a.docx");
        }

        @Test
        @DisplayName("强制下载时返回 attachment 与二进制媒体类型")
        void downloadToStream_forceDownload_returnsAttachmentResponse() throws Exception {
            byte[] content = "download-content".getBytes(StandardCharsets.UTF_8);
            ReflectionTestUtils.setField(param, "proxyLinkForceDownload", true);
            when(sardine.get("http://webdav.example/base/docs/a.docx"))
                    .thenReturn(new ContentLengthInputStream(new ByteArrayInputStream(content), (long) content.length));

            ResponseEntity<Resource> response = service.downloadToStream("/docs/a.docx");

            assertEquals(MediaType.APPLICATION_OCTET_STREAM, response.getHeaders().getContentType());
            assertEquals("attachment", response.getHeaders().getContentDisposition().getType());
            assertEquals("a.docx", response.getHeaders().getContentDisposition().getFilename());
            assertEquals("nosniff", response.getHeaders().getFirst("X-Content-Type-Options"));
            try (InputStream inputStream = response.getBody().getInputStream()) {
                assertArrayEquals(content, inputStream.readAllBytes());
            }
        }

    }

    @Nested
    @DisplayName("copyFile")
    class CopyFile {

        private static final String SOURCE_URL = "http://webdav.example/base/docs/a.docx";

        private static final String TARGET_URL = "http://webdav.example/base/archive/a.docx";

        @Test
        @DisplayName("服务端 COPY 成功时直接返回")
        void copyFile_serverCopySuccess_returnsTrue() throws Exception {
            boolean result = service.copyFile("/docs", "a.docx", "/archive", "a.docx");

            assertTrue(result);
            verify(sardine).copy(SOURCE_URL, TARGET_URL);
            verifyNoMoreInteractions(sardine);
        }

        @Test
        @DisplayName("跨目录 COPY 返回 400 时使用服务端临时副本和 MOVE")
        void copyFile_crossDirectoryCopyBadRequest_usesServerSideCopyAndMove() throws Exception {
            SardineException copyException = new SardineException("Unexpected response", 400, "Bad Request");
            doThrow(copyException).when(sardine).copy(SOURCE_URL, TARGET_URL);

            boolean result = service.copyFile("/docs", "a.docx", "/archive", "a.docx");

            assertTrue(result);
            InOrder inOrder = inOrder(sardine);
            inOrder.verify(sardine).copy(SOURCE_URL, TARGET_URL);
            ArgumentCaptor<String> temporaryPathCaptor = ArgumentCaptor.forClass(String.class);
            inOrder.verify(sardine).copy(eq(SOURCE_URL), temporaryPathCaptor.capture());
            String temporaryPath = temporaryPathCaptor.getValue();
            assertTrue(temporaryPath.startsWith("http://webdav.example/base/docs/.zfile-copy-"));
            assertTrue(temporaryPath.endsWith(".tmp"));
            inOrder.verify(sardine).move(temporaryPath, TARGET_URL);
            verify(sardine, never()).get(anyString());
            verifyNoMoreInteractions(sardine);
        }

        @Test
        @DisplayName("配置不回退时 COPY 返回 400 直接抛错")
        void copyFile_fallbackDisabled_doesNotFallback() throws Exception {
            ReflectionTestUtils.setField(param, "copyFallbackLevel", WebdavCopyFallbackLevel.NONE.getValue());
            SardineException copyException = new SardineException("Unexpected response", 400, "Bad Request");
            doThrow(copyException).when(sardine).copy(SOURCE_URL, TARGET_URL);

            RuntimeException exception = assertThrows(RuntimeException.class,
                    () -> service.copyFile("/docs", "a.docx", "/archive", "a.docx"));

            assertEquals(copyException, exception.getCause());
            verify(sardine).copy(SOURCE_URL, TARGET_URL);
            verifyNoMoreInteractions(sardine);
        }

        @Test
        @DisplayName("流式回退在服务端 COPY+MOVE 失败后直接传递文件流")
        void copyFile_streamFallback_streamsWithoutBufferingWholeFile() throws Exception {
            ReflectionTestUtils.setField(param, "copyFallbackLevel", WebdavCopyFallbackLevel.STREAM.getValue());
            SardineException copyException = new SardineException("Unexpected response", 400, "Bad Request");
            IOException moveException = new IOException("move failed");
            byte[] content = "stream-copy-content".getBytes(StandardCharsets.UTF_8);
            ContentLengthInputStream sourceStream =
                    new ContentLengthInputStream(new ByteArrayInputStream(content), (long) content.length);
            doThrow(copyException).when(sardine).copy(SOURCE_URL, TARGET_URL);
            doThrow(moveException).when(sardine).move(anyString(), eq(TARGET_URL));
            when(sardine.get(SOURCE_URL)).thenReturn(sourceStream);

            boolean result = service.copyFile("/docs", "a.docx", "/archive", "a.docx");

            assertTrue(result);
            InOrder inOrder = inOrder(sardine);
            inOrder.verify(sardine).copy(SOURCE_URL, TARGET_URL);
            ArgumentCaptor<String> temporaryPathCaptor = ArgumentCaptor.forClass(String.class);
            inOrder.verify(sardine).copy(eq(SOURCE_URL), temporaryPathCaptor.capture());
            String temporaryPath = temporaryPathCaptor.getValue();
            inOrder.verify(sardine).move(temporaryPath, TARGET_URL);
            inOrder.verify(sardine).delete(temporaryPath);
            inOrder.verify(sardine).get(SOURCE_URL);
            inOrder.verify(sardine).put(eq(TARGET_URL), same(sourceStream), isNull(), eq(true), eq((long) content.length));
            verifyNoMoreInteractions(sardine);
        }

        @Test
        @DisplayName("兼容 MOVE 失败时清理临时副本")
        void copyFile_compatibilityMoveFailed_deletesTemporaryCopy() throws Exception {
            SardineException copyException = new SardineException("Unexpected response", 400, "Bad Request");
            IOException moveException = new IOException("move failed");
            doThrow(copyException).when(sardine).copy(SOURCE_URL, TARGET_URL);
            doThrow(moveException).when(sardine).move(anyString(), eq(TARGET_URL));

            RuntimeException exception = assertThrows(RuntimeException.class,
                    () -> service.copyFile("/docs", "a.docx", "/archive", "a.docx"));

            assertEquals(moveException, exception.getCause());
            assertArrayEquals(new Throwable[] {copyException}, moveException.getSuppressed());
            InOrder inOrder = inOrder(sardine);
            inOrder.verify(sardine).copy(SOURCE_URL, TARGET_URL);
            ArgumentCaptor<String> temporaryPathCaptor = ArgumentCaptor.forClass(String.class);
            inOrder.verify(sardine).copy(eq(SOURCE_URL), temporaryPathCaptor.capture());
            String temporaryPath = temporaryPathCaptor.getValue();
            inOrder.verify(sardine).move(temporaryPath, TARGET_URL);
            inOrder.verify(sardine).delete(temporaryPath);
            verifyNoMoreInteractions(sardine);
        }

        @Test
        @DisplayName("非 400 错误不触发兼容流程")
        void copyFile_nonBadRequest_doesNotFallback() throws Exception {
            SardineException copyException = new SardineException("Unexpected response", 403, "Forbidden");
            doThrow(copyException).when(sardine).copy(SOURCE_URL, TARGET_URL);

            RuntimeException exception = assertThrows(RuntimeException.class,
                    () -> service.copyFile("/docs", "a.docx", "/archive", "a.docx"));

            assertEquals(copyException, exception.getCause());
            verify(sardine).copy(SOURCE_URL, TARGET_URL);
            verifyNoMoreInteractions(sardine);
        }

        @Test
        @DisplayName("同目录 COPY 返回 400 时不触发兼容流程")
        void copyFile_sameDirectoryCopyBadRequest_doesNotFallback() throws Exception {
            String sameFolderTargetUrl = "http://webdav.example/base/docs/b.docx";
            SardineException copyException = new SardineException("Unexpected response", 400, "Bad Request");
            doThrow(copyException).when(sardine).copy(SOURCE_URL, sameFolderTargetUrl);

            RuntimeException exception = assertThrows(RuntimeException.class,
                    () -> service.copyFile("/docs", "a.docx", "/docs/", "b.docx"));

            assertEquals(copyException, exception.getCause());
            verify(sardine).copy(SOURCE_URL, sameFolderTargetUrl);
            verifyNoMoreInteractions(sardine);
        }

    }

    @Nested
    @DisplayName("probeCopyCapability")
    class ProbeCopyCapability {

        @Test
        @DisplayName("跨目录 COPY 可用时建议不回退并清理临时目录")
        void probeCopyCapability_directCopySupported_recommendsNone() throws Exception {
            WebdavCopyCapabilityResult result = service.probeCopyCapability();

            assertTrue(result.isSuccess());
            assertTrue(result.isCleanupSuccess());
            assertEquals(Boolean.TRUE, result.getDirectCopySupported());
            assertEquals(null, result.getServerSideFallbackSupported());
            assertEquals(null, result.getStreamFallbackSupported());
            assertEquals(WebdavCopyFallbackLevel.NONE.getValue(), result.getRecommendedFallbackLevel());
            InOrder inOrder = inOrder(sardine);
            inOrder.verify(sardine, times(3)).createDirectory(anyString());
            inOrder.verify(sardine).put(anyString(), eq("zfile-webdav-copy-probe".getBytes(StandardCharsets.UTF_8)));
            inOrder.verify(sardine).copy(anyString(), anyString());
            inOrder.verify(sardine).delete(anyString());
            verify(sardine, never()).move(anyString(), anyString());
            verify(sardine, never()).get(anyString());
            verifyNoMoreInteractions(sardine);
        }

        @Test
        @DisplayName("跨目录 COPY 不可用时探测服务端 COPY+MOVE 并给出建议")
        void probeCopyCapability_directCopyFailed_recommendsServerSideFallback() throws Exception {
            doAnswer(invocation -> {
                String targetPath = invocation.getArgument(1);
                if (targetPath.endsWith("/target/direct.bin")) {
                    throw new SardineException("Unexpected response", 400, "Bad Request");
                }
                return null;
            }).when(sardine).copy(anyString(), anyString());

            WebdavCopyCapabilityResult result = service.probeCopyCapability();

            assertTrue(result.isSuccess());
            assertTrue(result.isCleanupSuccess());
            assertEquals(Boolean.FALSE, result.getDirectCopySupported());
            assertEquals(Boolean.TRUE, result.getServerSideFallbackSupported());
            assertEquals(null, result.getStreamFallbackSupported());
            assertEquals(WebdavCopyFallbackLevel.SERVER_SIDE.getValue(), result.getRecommendedFallbackLevel());
            verify(sardine).move(anyString(), anyString());
            verify(sardine, never()).get(anyString());
        }

    }

    @Nested
    @DisplayName("路径安全校验")
    class PathSecurity {

        @ParameterizedTest(name = "{0}")
        @MethodSource("traversalOperations")
        @DisplayName("目录穿越路径被拒绝且不触达后端")
        void traversalPath_rejected(String operation, ThrowingConsumer<WebdavServiceImpl> invoke) {
            assertThrows(FilePathSecurityBizException.class, () -> invoke.accept(service));

            verifyNoInteractions(sardine);
        }

        static Stream<Arguments> traversalOperations() {
            return Stream.of(
                    Arguments.of("fileList", (ThrowingConsumer<WebdavServiceImpl>) s -> s.fileList("/../")),
                    Arguments.of("fileList 编码", (ThrowingConsumer<WebdavServiceImpl>) s -> s.fileList("/%2e%2e/")),
                    Arguments.of("getFileItem", (ThrowingConsumer<WebdavServiceImpl>) s -> s.getFileItem("/../secret.txt")),
                    Arguments.of("uploadFile", (ThrowingConsumer<WebdavServiceImpl>) s -> s.uploadFile("/../evil.txt", new ByteArrayInputStream(new byte[0]), 1L)),
                    Arguments.of("downloadToStream", (ThrowingConsumer<WebdavServiceImpl>) s -> s.downloadToStream("/../secret.txt")),
                    Arguments.of("downloadToStream 双重编码", (ThrowingConsumer<WebdavServiceImpl>) s -> s.downloadToStream("/%252e%252e/secret.txt")),
                    Arguments.of("newFolder", (ThrowingConsumer<WebdavServiceImpl>) s -> s.newFolder("/../", "newfolder")),
                    Arguments.of("deleteFile", (ThrowingConsumer<WebdavServiceImpl>) s -> s.deleteFile("/../", "secret.txt")),
                    Arguments.of("copyFile 目标路径", (ThrowingConsumer<WebdavServiceImpl>) s -> s.copyFile("/docs", "a.docx", "/../", "b.docx")),
                    Arguments.of("moveFolder", (ThrowingConsumer<WebdavServiceImpl>) s -> s.moveFolder("/../", "docs", "/archive", "docs")),
                    Arguments.of("getUploadUrl", (ThrowingConsumer<WebdavServiceImpl>) s -> s.getUploadUrl("/../", "a.txt", 1L)));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("separatorNameOperations")
        @DisplayName("文件名包含路径分隔符时被拒绝且不触达后端")
        void nameWithSeparator_rejected(String operation, ThrowingConsumer<WebdavServiceImpl> invoke) {
            assertThrows(FilePathSecurityBizException.class, () -> invoke.accept(service));

            verifyNoInteractions(sardine);
        }

        static Stream<Arguments> separatorNameOperations() {
            return Stream.of(
                    Arguments.of("newFolder 反斜杠", (ThrowingConsumer<WebdavServiceImpl>) s -> s.newFolder("/docs", "a\\b")),
                    Arguments.of("deleteFile 斜杠", (ThrowingConsumer<WebdavServiceImpl>) s -> s.deleteFile("/docs", "a/b.txt")),
                    Arguments.of("copyFile 目标名称", (ThrowingConsumer<WebdavServiceImpl>) s -> s.copyFile("/docs", "a.docx", "/archive", "b/c.docx")),
                    Arguments.of("copyFolder 目标名称", (ThrowingConsumer<WebdavServiceImpl>) s -> s.copyFolder("/docs", "a", "/archive", "b/c")),
                    Arguments.of("moveFolder 源名称", (ThrowingConsumer<WebdavServiceImpl>) s -> s.moveFolder("/docs", "a\\b", "/archive", "b")));
        }

        @Test
        @DisplayName("重定向模式 getDownloadUrl 拒绝目录穿越路径")
        void getDownloadUrl_redirectModeTraversalPath_rejected() {
            ReflectionTestUtils.setField(param, "redirectMode", true);

            assertThrows(FilePathSecurityBizException.class, () -> service.getDownloadUrl("/../secret.txt"));

            verifyNoInteractions(sardine);
        }

    }

}