package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.exception.biz.StorageSourceIllegalOperationBizException;
import im.zhaojun.zfile.core.net.rest.throttle.UnlimitedTransferRateLimiter;
import im.zhaojun.zfile.core.util.RequestHolder;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.share.context.ShareAccessContext;
import im.zhaojun.zfile.module.storage.extension.NoopFolderOperationGuard;
import im.zhaojun.zfile.module.storage.extension.ProtectedPathGuard;
import im.zhaojun.zfile.module.storage.extension.UploadRules;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.LocalParam;
import im.zhaojun.zfile.module.storage.service.base.AbstractS3BaseFileService;
import im.zhaojun.zfile.module.storage.service.impl.LocalServiceImpl;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import im.zhaojun.zfile.testutil.SpringUtilTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DisplayName("可执行内容文件操作")
class ActiveContentFileOperationsTest {

    @TempDir
    private Path tempDir;

    private final UserStorageSourceService permissions = mock(UserStorageSourceService.class);

    private final SystemConfigDTO config = new SystemConfigDTO();

    private final ActiveContentSecurityService security = new ActiveContentSecurityService();

    private final FileOperationOrchestrator operations = new FileOperationOrchestrator();

    private final StoragePermissionService storagePermissionService = mock(StoragePermissionService.class);

    private final UploadRules uploadRules = mock(UploadRules.class);

    private LocalServiceImpl local;

    private LocalParam param;

    private Path userRoot;

    private Object previousBeanFactory;

    @BeforeEach
    void setUp() throws Exception {
        SystemConfigService configService = mock(SystemConfigService.class);
        when(configService.getSystemConfig()).thenReturn(config);
        ReflectionTestUtils.setField(security, "systemConfigService", configService);
        ReflectionTestUtils.setField(security, "userStorageSourceService", permissions);
        ReflectionTestUtils.setField(operations, "activeContentSecurityService", security);
        ReflectionTestUtils.setField(operations, "storagePermissionService", storagePermissionService);
        ReflectionTestUtils.setField(operations, "uploadRules", uploadRules);
        ReflectionTestUtils.setField(operations, "protectedPathGuard", mock(ProtectedPathGuard.class));
        ReflectionTestUtils.setField(operations, "folderOperationGuard", new NoopFolderOperationGuard());
        StorageSourceService sourceService = mock(StorageSourceService.class);
        when(sourceService.findStorageKeyById(1)).thenReturn("local");
        ReflectionTestUtils.setField(operations, "storageSourceService", sourceService);
        userRoot = Files.createDirectories(tempDir.resolve("members/test"));
        Files.createDirectory(userRoot.resolve("copies"));
        local = new LocalServiceImpl();
        ShareAccessContext.setShareAccess("fixture", "/members/test", 1);
        param = new LocalParam();
        ReflectionTestUtils.setField(param, "filePath", tempDir.toString());
        ReflectionTestUtils.setField(local, "param", param);
        ReflectionTestUtils.setField(local, "storageId", 1);
        ReflectionTestUtils.setField(local, "activeContentSecurityService", security);
        previousBeanFactory = SpringUtilTestSupport.install(security, new UnlimitedTransferRateLimiter());
    }

    @AfterEach
    void tearDown() {
        SpringUtilTestSupport.restore(previousBeanFactory);
        ShareAccessContext.clear();
        RequestContextHolder.resetRequestAttributes();
    }

    @Nested
    @DisplayName("上传及文件类型变更")
    class WriteOperations {

        @ParameterizedTest
        @ValueSource(strings = {"a.html", "a.HTM", "a.xhtml", "a.SVG"})
        @DisplayName("未授权上传在写盘前拒绝")
        void uploadFile_withoutPermission_shouldNotCreateFile(String name) {
            var error = assertThrows(StorageSourceIllegalOperationBizException.class,
                    () -> operations.uploadFile(local, "/" + name, InputStream.nullInputStream(), 0L));
            assertEquals("uploadActiveContent", error.getAction());
            assertFalse(Files.exists(userRoot.resolve(name)));
        }

        @Test
        @DisplayName("已授权上传在用户根目录写入文件")
        void uploadFile_withPermission_shouldWriteUnderUserRoot() throws Exception {
            when(permissions.checkCurrentUserPermission(1, FileOperatorTypeEnum.UPLOAD_ACTIVE_CONTENT)).thenReturn(true);
            byte[] content = "<h1>preview</h1>".getBytes(StandardCharsets.UTF_8);
            operations.uploadFile(local, "/a.html", new ByteArrayInputStream(content), (long) content.length);
            assertArrayEquals(content, Files.readAllBytes(userRoot.resolve("a.html")));
            assertFalse(Files.exists(tempDir.resolve("a.html")));
        }

        @Test
        @DisplayName("S3 分片入口在签发上传会话前拒绝未授权文件")
        void getUploadUrl_s3WithoutPermission_shouldNotCreateSession() {
            AbstractS3BaseFileService<?> s3 = mock(AbstractS3BaseFileService.class);
            when(s3.getStorageId()).thenReturn(1);
            when(s3.getCurrentUserBasePath()).thenReturn("/members/test");
            assertThrows(StorageSourceIllegalOperationBizException.class,
                    () -> operations.getUploadUrl(s3, "/", "a.html", 10_000_000L));
            verify(s3, never()).getUploadUrl(anyString(), anyString(), anyLong());
        }

        @ParameterizedTest
        @ValueSource(strings = {"rename", "move", "copy"})
        @DisplayName("普通文件变为可执行内容时拒绝且源文件保持不变")
        void changeFile_withoutPermission_shouldPreserveSource(String operation) throws Exception {
            Files.writeString(userRoot.resolve("a.txt"), "source");
            assertThrows(StorageSourceIllegalOperationBizException.class,
                    () -> changeFile(operation, "a.txt", "b.html"));
            assertEquals("source", Files.readString(userRoot.resolve("a.txt")));
            assertFalse(Files.exists(userRoot.resolve("b.html")));
        }

        @ParameterizedTest
        @ValueSource(strings = {"rename", "move", "copy"})
        @DisplayName("已是可执行内容的源文件允许变更名称和位置")
        void changeFile_existingActiveContent_shouldAllow(String operation) throws Exception {
            Files.writeString(userRoot.resolve("a.html"), "source");
            changeFile(operation, "a.html", "b.svg");
            Path target = userRoot.resolve("copy".equals(operation) ? "copies/b.svg" : "b.svg");
            assertEquals("source", Files.readString(target));
            if ("rename".equals(operation)) {
                verify(uploadRules).checkRename(1, "/members/test/a.html", "/members/test/b.svg", FileTypeEnum.FILE);
            }
            verifyNoInteractions(permissions);
        }

        @Test
        @DisplayName("文件夹带可执行内容后缀仍允许重命名移动复制")
        void changeFolder_activeExtension_shouldAllow() throws Exception {
            Files.createDirectory(userRoot.resolve("folder"));
            operations.renameFolder(local, "/", "folder", "a.html");
            verify(uploadRules).checkRename(1, "/members/test/folder", "/members/test/a.html", FileTypeEnum.FOLDER);
            operations.moveFolder(local, "/", "a.html", "/", "b.svg");
            operations.copyFolder(local, "/", "b.svg", "/copies", "b.svg");
            assertTrue(Files.isDirectory(userRoot.resolve("b.svg")));
            assertTrue(Files.isDirectory(userRoot.resolve("copies/b.svg")));
            verifyNoInteractions(permissions);
        }

        private void changeFile(String operation, String source, String target) {
            switch (operation) {
                case "rename" -> operations.renameFile(local, "/", source, target);
                case "move" -> operations.moveFile(local, "/", source, "/", target);
                case "copy" -> operations.copyFile(local, "/", source, "/copies", target);
                default -> throw new IllegalArgumentException(operation);
            }
        }

    }

    @Nested
    @DisplayName("HTTP 下载展示")
    class DownloadResponses {

        @ParameterizedTest
        @ValueSource(strings = {"a.html", "a.HTM", "a.xhtml"})
        @DisplayName("默认 HTML 下载是二进制附件且原始内容仍可读取")
        void downloadToStream_html_shouldBeAttachment(String name) throws Exception {
            Files.writeString(userRoot.resolve(name), "<h1>preview</h1>");
            var response = local.downloadToStream("/members/test/" + name);
            assertEquals(MediaType.APPLICATION_OCTET_STREAM, response.getHeaders().getContentType());
            assertEquals("attachment", response.getHeaders().getContentDisposition().getType());
            assertEquals(name, response.getHeaders().getContentDisposition().getFilename());
            assertEquals("nosniff", response.getHeaders().getFirst("X-Content-Type-Options"));
            try (InputStream content = response.getBody().getInputStream()) {
                assertEquals("<h1>preview</h1>", new String(content.readAllBytes(), StandardCharsets.UTF_8));
            }
        }

        @Test
        @DisplayName("SVG 本地响应与流式代理响应都隔离文档且保留图片 MIME")
        void downloadToStream_svg_shouldSandboxBothResponsePaths() throws Exception {
            Files.writeString(userRoot.resolve("a.svg"), "<svg/>");
            var localResponse = local.downloadToStream("/members/test/a.svg");
            assertEquals("image/svg+xml", localResponse.getHeaders().getContentType().toString());
            assertEquals("sandbox; script-src 'none'", localResponse.getHeaders().getFirst("Content-Security-Policy"));
            MockHttpServletRequest request = new MockHttpServletRequest();
            request.addHeader(HttpHeaders.RANGE, "bytes=0-2");
            MockHttpServletResponse response = new MockHttpServletResponse();
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request, response));
            RequestHolder.writeFile(new ByteArrayInputStream("<svg/>".getBytes(StandardCharsets.UTF_8)),
                    "a.svg", 6L, 0, false, false);
            assertEquals(206, response.getStatus());
            assertEquals("<sv", response.getContentAsString());
            assertEquals("image/svg+xml", response.getContentType());
            assertEquals("inline", ContentDisposition.parse(response.getHeader(HttpHeaders.CONTENT_DISPOSITION)).getType());
            assertEquals("sandbox; script-src 'none'", response.getHeader("Content-Security-Policy"));
            assertEquals("nosniff", response.getHeader("X-Content-Type-Options"));
        }

        @Test
        @DisplayName("开启预览后仍以存储源强制下载为准")
        void downloadToStream_previewEnabled_shouldRespectForceDownload() throws Exception {
            Files.writeString(userRoot.resolve("a.html"), "html");
            config.setAllowActiveContentPreview(true);
            var inline = local.downloadToStream("/members/test/a.html");
            assertEquals(MediaType.TEXT_HTML, inline.getHeaders().getContentType());
            assertEquals("inline", inline.getHeaders().getContentDisposition().getType());
            ReflectionTestUtils.setField(param, "proxyLinkForceDownload", true);
            var attachment = local.downloadToStream("/members/test/a.html");
            assertEquals("attachment", attachment.getHeaders().getContentDisposition().getType());
            assertEquals(MediaType.APPLICATION_OCTET_STREAM, attachment.getHeaders().getContentType());
            assertThrows(StorageSourceIllegalOperationBizException.class,
                    () -> operations.uploadFile(local, "/b.html", InputStream.nullInputStream(), 0L));
        }

    }

}