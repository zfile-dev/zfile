package im.zhaojun.zfile.module.storage.controller.tus;

import com.sun.net.httpserver.HttpServer;
import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.GlobalExceptionHandler;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.storage.extension.UploadRules;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.model.enums.AuditLogSceneEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.share.context.ShareAccessContext;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.UploadConflictStrategyEnum;
import im.zhaojun.zfile.module.storage.model.param.ProxyTransferParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.model.result.UploadConflictDecision;
import im.zhaojun.zfile.module.storage.service.FileOperationOrchestrator;
import im.zhaojun.zfile.module.storage.service.ActiveContentSecurityService;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService;
import im.zhaojun.zfile.module.storage.tus.TusUploadConstant;
import im.zhaojun.zfile.module.storage.tus.TusUploadServiceManager;
import im.zhaojun.zfile.module.storage.support.S3ProxyHttpClients;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import im.zhaojun.zfile.module.user.service.UserQueryService;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletRequest;
import me.desair.tus.server.HttpHeader;
import me.desair.tus.server.TusFileUploadService;
import me.desair.tus.server.exception.UploadAlreadyLockedException;
import me.desair.tus.server.upload.UploadInfo;
import im.zhaojun.zfile.testutil.StorageSourceContextTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.util.function.ThrowingFunction;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * {@link TusUploadController} 单元测试。
 *
 * @author zhaojun
 */
@DisplayName("TusUploadController 单元测试")
class TusUploadControllerTest {

    private final TusUploadServiceManager tusUploadServiceManager = mock(TusUploadServiceManager.class);

    private final FileOperationOrchestrator fileOperationOrchestrator = mock(FileOperationOrchestrator.class);

    private final UserStorageSourceService userStorageSourceService = mock(UserStorageSourceService.class);

    private final UploadRules uploadRules = mock(UploadRules.class);

    private final TusFileUploadService tusFileUploadService = mock(TusFileUploadService.class);

    private final UserQueryService userQueryService = mock(UserQueryService.class);

    private final AuditLogService auditLogService = mock(AuditLogService.class);

    private final Object previousUserQueryService = ReflectionTestUtils.getField(ZFileAuthUtil.class, "userQueryService");

    TusUploadControllerTest() {
        ReflectionTestUtils.setField(ZFileAuthUtil.class, "userQueryService", userQueryService);
    }

    @AfterEach
    void tearDown() {
        ShareAccessContext.clear();
        ReflectionTestUtils.setField(ZFileAuthUtil.class, "userQueryService", previousUserQueryService);
        StorageSourceContextTestSupport.clear();
    }

    @Nested
    @DisplayName("handle")
    class HandleTest {

        @Test
        @DisplayName("可执行内容无权限时在创建会话前返回明确的 403")
        void handle_activeContentWithoutPermission_shouldRejectBeforeSessionCreation() throws Exception {
            TusUploadController controller = createController();
            StorageSourceContextTestSupport.register("local", 1, new StubProxyTransferService(1));
            when(tusUploadServiceManager.currentService()).thenReturn(tusFileUploadService);
            when(userStorageSourceService.checkCurrentUserPermission(1, FileOperatorTypeEnum.UPLOAD)).thenReturn(true);
            ShareAccessContext.setShareAccess("share", "/", 7);
            MockHttpServletResponse response = new MockHttpServletResponse();

            controller.handle(postRequest("local", "/docs/", "a.HTML"), response);

            assertEquals(403, response.getStatus());
            assertEquals("缺少「上传可执行内容」权限", response.getErrorMessage());
            org.mockito.Mockito.verifyNoInteractions(tusFileUploadService);
        }

        @Test
        @DisplayName("可执行内容已授权时允许创建会话")
        void handle_activeContentWithPermission_shouldCreateSession() throws Exception {
            TusUploadController controller = createController();
            StorageSourceContextTestSupport.register("local", 1, new StubProxyTransferService(1));
            when(tusUploadServiceManager.currentService()).thenReturn(tusFileUploadService);
            when(userStorageSourceService.checkCurrentUserPermission(1, FileOperatorTypeEnum.UPLOAD)).thenReturn(true);
            when(userStorageSourceService.checkCurrentUserPermission(1, FileOperatorTypeEnum.UPLOAD_ACTIVE_CONTENT)).thenReturn(true);
            ShareAccessContext.setShareAccess("share", "/", 7);
            MockHttpServletRequest request = postRequest("local", "/docs/", "a.svg");
            MockHttpServletResponse response = new MockHttpServletResponse();

            controller.handle(request, response);

            verify(tusFileUploadService).process(request, response, "7");
        }

        @Test
        @DisplayName("tus 服务未初始化时应返回 503")
        void handle_serviceMissing_shouldReturnUnavailable() throws Exception {
            TusUploadController controller = createController();
            MockHttpServletResponse response = new MockHttpServletResponse();
            when(tusUploadServiceManager.currentService()).thenReturn(null);
            ShareAccessContext.setShareAccess("share", "/", 7);

            controller.handle(new MockHttpServletRequest("POST", TusUploadConstant.DEFAULT_UPLOAD_URI), response);

            assertEquals(503, response.getStatus());
        }

        @Test
        @DisplayName("POST metadata 缺少存储源或文件名时应返回 400")
        void handle_postMissingMetadata_shouldReturnBadRequest() throws Exception {
            TusUploadController controller = createController();
            MockHttpServletRequest request = new MockHttpServletRequest("POST", TusUploadConstant.DEFAULT_UPLOAD_URI);
            MockHttpServletResponse response = new MockHttpServletResponse();
            request.addHeader(HttpHeader.UPLOAD_METADATA, metadata(Map.of(TusUploadConstant.META_PATH, "/docs/")));
            when(tusUploadServiceManager.currentService()).thenReturn(tusFileUploadService);
            ShareAccessContext.setShareAccess("share", "/", 7);

            controller.handle(request, response);

            assertEquals(400, response.getStatus());
        }

        @Test
        @DisplayName("POST 上传权限不足时应返回 403 且不交给 tus 库处理")
        void handle_postPermissionDenied_shouldReturnForbidden() throws Exception {
            TusUploadController controller = createController();
            StubProxyTransferService fileService = new StubProxyTransferService(1);
            StorageSourceContextTestSupport.register("local", 1, fileService);
            MockHttpServletRequest request = postRequest("local", "/docs/", "a.txt");
            MockHttpServletResponse response = new MockHttpServletResponse();
            when(tusUploadServiceManager.currentService()).thenReturn(tusFileUploadService);
            when(userStorageSourceService.checkCurrentUserPermission(
                    1, im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum.UPLOAD)).thenReturn(false);
            ShareAccessContext.setShareAccess("share", "/", 7);

            controller.handle(request, response);

            assertEquals(403, response.getStatus());
            org.mockito.Mockito.verify(tusFileUploadService, org.mockito.Mockito.never())
                    .process(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        }

        @Test
        @DisplayName("POST 校验通过时应检查上传规则并交给 tus 库处理")
        void handle_postAllowed_shouldProcess() throws Exception {
            TusUploadController controller = createController();
            StubProxyTransferService fileService = new StubProxyTransferService(1);
            StorageSourceContextTestSupport.register("local", 1, fileService);
            MockHttpServletRequest request = postRequest("local", "/docs/", "a.txt");
            MockHttpServletResponse response = new MockHttpServletResponse();
            when(tusUploadServiceManager.currentService()).thenReturn(tusFileUploadService);
            when(userStorageSourceService.checkCurrentUserPermission(
                    1, im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum.UPLOAD)).thenReturn(true);
            ShareAccessContext.setShareAccess("share", "/", 7);

            controller.handle(request, response);

            verify(uploadRules).checkUpload(1, "/base/docs/a.txt", FileTypeEnum.FILE);
            verify(tusFileUploadService).process(request, response, "7");
        }

        @Test
        @DisplayName("PATCH 命中上传限速时应包装请求后交给 tus 库处理")
        void handle_patchUploadLimit_shouldWrapRequest() throws Exception {
            TusUploadController controller = createController();
            StubProxyTransferService fileService = new StubProxyTransferService(1);
            fileService.currentProxyUploadLimitSpeed = 128;
            StorageSourceContextTestSupport.register("local", 1, fileService);
            MockHttpServletRequest request = new MockHttpServletRequest("PATCH", "/api/tus/upload/session-1");
            request.setContent("abc".getBytes(StandardCharsets.UTF_8));
            MockHttpServletResponse response = new MockHttpServletResponse();
            UploadInfo uploadInfo = uploadInfo(metadata(Map.of(TusUploadConstant.META_STORAGE_KEY, "local")), 0L, 10L);
            when(tusUploadServiceManager.currentService()).thenReturn(tusFileUploadService);
            when(tusFileUploadService.getUploadInfo("/api/tus/upload/session-1", "7")).thenReturn(uploadInfo);
            when(userStorageSourceService.checkCurrentUserPermission(
                    1, im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum.UPLOAD)).thenReturn(true);
            ShareAccessContext.setShareAccess("share", "/", 7);

            controller.handle(request, response);

            ArgumentCaptor<HttpServletRequest> requestCaptor = ArgumentCaptor.forClass(HttpServletRequest.class);
            verify(tusFileUploadService).process(requestCaptor.capture(), org.mockito.ArgumentMatchers.eq(response), org.mockito.ArgumentMatchers.eq("7"));
            assertNotSame(request, requestCaptor.getValue());
            assertEquals(Boolean.TRUE, request.getAttribute(AbstractProxyTransferService.REQUEST_ATTRIBUTE_PROXY_UPLOAD_LIMITED));
        }

        @Test
        @DisplayName("PATCH 上传完成时应转存到代理传输服务并删除 tus 会话")
        void handle_patchComplete_shouldUploadToStorageAndDeleteSession() throws Exception {
            TusUploadController controller = createController();
            StubProxyTransferService fileService = new StubProxyTransferService(1);
            StorageSourceContextTestSupport.register("local", 1, fileService);
            MockHttpServletRequest request = new MockHttpServletRequest("PATCH", "/api/tus/upload/session-2");
            MockHttpServletResponse response = new MockHttpServletResponse();
            UploadInfo uploadInfo = uploadInfo(metadata(Map.of(
                    TusUploadConstant.META_STORAGE_KEY, "local",
                    TusUploadConstant.META_PATH, "/docs/",
                    TusUploadConstant.META_FILENAME, "a.txt")), 10L, 10L);
            InputStream uploadedBytes = new ByteArrayInputStream("uploaded".getBytes(StandardCharsets.UTF_8));
            when(tusUploadServiceManager.currentService()).thenReturn(tusFileUploadService);
            when(tusFileUploadService.getUploadInfo("/api/tus/upload/session-2", "7")).thenReturn(uploadInfo);
            when(tusFileUploadService.getUploadedBytes("/api/tus/upload/session-2", "7")).thenReturn(uploadedBytes);
            when(userStorageSourceService.checkCurrentUserPermission(
                    1, im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum.UPLOAD)).thenReturn(true);
            AtomicReference<InputStream> writtenContent = new AtomicReference<>();
            when(fileOperationOrchestrator.uploadFileWithConflictStrategy(same(fileService), eq("/docs/"),
                    eq("a.txt"), eq(UploadConflictStrategyEnum.OVERWRITE), eq(10L), any()))
                    .thenAnswer(invocation -> {
                        UploadConflictDecision decision = UploadConflictDecision.upload("/docs/", "a.txt", "a(1).txt");
                        ThrowingFunction<UploadConflictDecision, InputStream> content = invocation.getArgument(5);
                        writtenContent.set(content.applyWithException(decision));
                        return decision;
                    });
            ShareAccessContext.setShareAccess("share", "/", 7);

            controller.handle(request, response);

            assertSame(uploadedBytes, writtenContent.get());
            assertEquals("a%281%29.txt", response.getHeader("X-Zfile-Upload-Final-Name"));
            verify(tusFileUploadService).deleteUpload("/api/tus/upload/session-2", "7");
            ArgumentCaptor<Object> detailCaptor = ArgumentCaptor.forClass(Object.class);
            verify(auditLogService).success(org.mockito.ArgumentMatchers.eq(AuditLogActionEnum.FILE_UPLOAD),
                    org.mockito.ArgumentMatchers.eq("FILE"),
                    org.mockito.ArgumentMatchers.isNull(),
                    org.mockito.ArgumentMatchers.eq("a.txt"),
                    org.mockito.ArgumentMatchers.eq("上传成功"),
                    detailCaptor.capture());
            @SuppressWarnings("unchecked")
            Map<String, Object> detail = (Map<String, Object>) detailCaptor.getValue();
            assertEquals("local", detail.get("storageKey"));
            assertEquals("/docs/", detail.get("path"));
            assertEquals("a.txt", detail.get("name"));
            assertEquals("/docs/a.txt", detail.get("pathAndName"));
            assertEquals(10L, detail.get("contentLength"));
            assertEquals(AuditLogSceneEnum.TUS.getValue(), detail.get("scene"));
        }

        @Test
        @DisplayName("PATCH 上传完成写入失败时应返回 500、清理上传会话并记录失败审计")
        void handle_patchCompleteFailed_shouldRespond500AndAuditFailure() throws Exception {
            TusUploadController controller = createController();
            StubProxyTransferService fileService = new StubProxyTransferService(1);
            RuntimeException uploadException = new RuntimeException(
                    "上传失败: https://upload.example.com/file?token=raw-token&Signature=secret");
            when(fileOperationOrchestrator.uploadFileWithConflictStrategy(same(fileService), eq("/docs/"),
                    eq("a.txt"), eq(UploadConflictStrategyEnum.OVERWRITE), eq(10L), any())).thenThrow(uploadException);
            StorageSourceContextTestSupport.register("local", 1, fileService);
            MockHttpServletRequest request = new MockHttpServletRequest("PATCH", "/api/tus/upload/session-3");
            MockHttpServletResponse response = new MockHttpServletResponse();
            UploadInfo uploadInfo = uploadInfo(metadata(Map.of(
                    TusUploadConstant.META_STORAGE_KEY, "local",
                    TusUploadConstant.META_PATH, "/docs/",
                    TusUploadConstant.META_FILENAME, "a.txt")), 10L, 10L);
            when(tusUploadServiceManager.currentService()).thenReturn(tusFileUploadService);
            when(tusFileUploadService.getUploadInfo("/api/tus/upload/session-3", "7")).thenReturn(uploadInfo);
            when(userStorageSourceService.checkCurrentUserPermission(
                    1, im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum.UPLOAD)).thenReturn(true);
            ShareAccessContext.setShareAccess("share", "/", 7);

            controller.handle(request, response);

            assertEquals(500, response.getStatus());
            verify(tusFileUploadService).deleteUpload("/api/tus/upload/session-3", "7");
            ArgumentCaptor<Object> detailCaptor = ArgumentCaptor.forClass(Object.class);
            verify(auditLogService).fail(org.mockito.ArgumentMatchers.eq(AuditLogActionEnum.FILE_UPLOAD),
                    org.mockito.ArgumentMatchers.eq("FILE"),
                    org.mockito.ArgumentMatchers.isNull(),
                    org.mockito.ArgumentMatchers.eq("a.txt"),
                    org.mockito.ArgumentMatchers.eq("上传失败"),
                    detailCaptor.capture());
            @SuppressWarnings("unchecked")
            Map<String, Object> detail = (Map<String, Object>) detailCaptor.getValue();
            org.junit.jupiter.api.Assertions.assertNotNull(detail.get("message"));
        }

        @Test
        @DisplayName("PATCH 完成阶段迟到冲突(failOnExist 命中已存在)且响应未提交时应回弹 409")
        void handle_patchComplete_lateConflictFailOnExist_shouldRespond409() throws Exception {
            TusUploadController controller = createController();
            StubProxyTransferService fileService = new StubProxyTransferService(1);
            when(fileOperationOrchestrator.uploadFileWithConflictStrategy(same(fileService), eq("/docs/"),
                    eq("a.txt"), eq(UploadConflictStrategyEnum.FAIL_ON_EXIST), eq(10L), any()))
                    .thenThrow(new BizException(ErrorCode.BIZ_FILE_ALREADY_EXIST));
            StorageSourceContextTestSupport.register("local", 1, fileService);
            MockHttpServletRequest request = new MockHttpServletRequest("PATCH", "/api/tus/upload/session-conflict");
            MockHttpServletResponse response = new MockHttpServletResponse();
            UploadInfo uploadInfo = uploadInfo(metadata(Map.of(
                    TusUploadConstant.META_STORAGE_KEY, "local",
                    TusUploadConstant.META_PATH, "/docs/",
                    TusUploadConstant.META_FILENAME, "a.txt",
                    TusUploadConstant.META_CONFLICT_STRATEGY, "failOnExist")), 10L, 10L);
            when(tusUploadServiceManager.currentService()).thenReturn(tusFileUploadService);
            when(tusFileUploadService.getUploadInfo("/api/tus/upload/session-conflict", "7")).thenReturn(uploadInfo);
            when(userStorageSourceService.checkCurrentUserPermission(
                    1, im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum.UPLOAD)).thenReturn(true);
            ShareAccessContext.setShareAccess("share", "/", 7);

            controller.handle(request, response);

            // 完成阶段"先 process 写 2xx, 后写存储"; 写存储时冲突且响应未提交 -> sendError(409) 能覆盖, 前端据此回弹"处理冲突"
            assertEquals(409, response.getStatus());
            verify(tusFileUploadService).deleteUpload("/api/tus/upload/session-conflict", "7");
        }

    }

    @Nested
    @DisplayName("完成请求的意外失败")
    class CompletionFailureTest {

        @Test
        @DisplayName("写入过程中出现意外异常时仍在已提交的响应中返回 JSON 错误结果")
        void complete_unexpectedFailure_shouldWriteErrorJson() throws Exception {
            TusUploadController controller = createController();
            StorageSourceContextTestSupport.register("local", 1, new StubProxyTransferService(1));
            when(tusUploadServiceManager.currentService()).thenReturn(tusFileUploadService);
            when(tusFileUploadService.getUploadInfo("/api/tus/upload/session-bad", "7")).thenReturn(uploadInfo(metadata(Map.of(
                    TusUploadConstant.META_STORAGE_KEY, "local",
                    TusUploadConstant.META_PATH, "/docs/",
                    TusUploadConstant.META_FILENAME, "a.txt",
                    TusUploadConstant.META_CONFLICT_STRATEGY, "unknown")), 10L, 10L));
            ShareAccessContext.setShareAccess("share", "/", 7);
            MockHttpServletResponse response = new MockHttpServletResponse();

            controller.complete("session-bad", new MockHttpServletRequest(), response);

            assertEquals(200, response.getStatus());
            assertEquals(ErrorCode.BIZ_UPLOAD_FILE_ERROR.getCode(),
                    JsonUtil.parseNode(response.getContentAsString(StandardCharsets.UTF_8)).path("code").asText());
            verifyNoInteractions(fileOperationOrchestrator);
        }

    }

    @Nested
    @DisplayName("真实 tus 服务的单文件大小限制")
    class UploadSizeLimitTest {

        @TempDir
        Path storagePath;

        private final TusUploadServiceManager serviceManager = new TusUploadServiceManager();

        private MockMvc mockMvc;

        @BeforeEach
        void setUp() {
            StorageSourceContextTestSupport.register("local", 1, new StubProxyTransferService(1));
            when(userStorageSourceService.checkCurrentUserPermission(
                    1, im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum.UPLOAD)).thenReturn(true);
            ShareAccessContext.setShareAccess("share", "/", 7);
            serviceManager.refresh(storagePath.toString(), 60000L, 1048576L);
            when(tusUploadServiceManager.currentService()).thenAnswer(invocation -> serviceManager.currentService());
            mockMvc = MockMvcBuilders.standaloneSetup(createController())
                    .setControllerAdvice(new GlobalExceptionHandler()).build();
        }

        @Test
        @DisplayName("超限返回 HTTP 413 及中文上限说明，不进入容器错误页")
        void handle_postUploadTooLarge_shouldReturnSizeLimitJson() throws Exception {
            MockHttpServletResponse response = mockMvc.perform(post(TusUploadConstant.DEFAULT_UPLOAD_URI)
                            .header(HttpHeader.TUS_RESUMABLE, "1.0.0")
                            .header(HttpHeader.UPLOAD_LENGTH, 1048577)
                            .header(HttpHeader.UPLOAD_METADATA,
                                    postRequest("local", "/docs/", "large.bin").getHeader(HttpHeader.UPLOAD_METADATA)))
                    .andExpect(status().isPayloadTooLarge())
                    .andExpect(header().string(HttpHeader.TUS_RESUMABLE, "1.0.0"))
                    .andExpect(jsonPath("$.code").value("41073"))
                    .andExpect(jsonPath("$.msg").value("文件超过系统限制，单文件上限 1 MB"))
                    .andReturn().getResponse();

            assertNull(response.getErrorMessage());
            assertNull(response.getHeader("Location"));
            assertEquals(response.getContentAsByteArray().length, response.getContentLength());
        }

    }

    @Nested
    @DisplayName("真实 tus 服务的取消上传审计")
    class AbortAuditTest {

        @TempDir
        Path storagePath;

        private final TusUploadServiceManager serviceManager = new TusUploadServiceManager();

        private MockMvc mockMvc;

        @BeforeEach
        void setUp() {
            StorageSourceContextTestSupport.register("local", 1, new StubProxyTransferService(1));
            when(userStorageSourceService.checkCurrentUserPermission(
                    1, im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum.UPLOAD)).thenReturn(true);
            ShareAccessContext.setShareAccess("share", "/", 7);
            serviceManager.refresh(storagePath.toString(), 60000L, 1048576L);
            when(tusUploadServiceManager.currentService()).thenAnswer(invocation -> serviceManager.currentService());
            mockMvc = MockMvcBuilders.standaloneSetup(createController())
                    .setControllerAdvice(new GlobalExceptionHandler()).build();
        }

        @Test
        @DisplayName("tus 删除会话返回 204 时记录取消成功")
        void handle_deleteExistingUpload_shouldAuditSuccess() throws Exception {
            String location = mockMvc.perform(post(TusUploadConstant.DEFAULT_UPLOAD_URI)
                            .header(HttpHeader.TUS_RESUMABLE, "1.0.0")
                            .header(HttpHeader.UPLOAD_LENGTH, 3)
                            .header(HttpHeader.UPLOAD_METADATA,
                                    postRequest("local", "/docs/", "a.txt").getHeader(HttpHeader.UPLOAD_METADATA)))
                    .andExpect(status().isCreated())
                    .andReturn().getResponse().getHeader("Location");
            String uploadUri = URI.create(location).getPath();

            mockMvc.perform(delete(uploadUri).header(HttpHeader.TUS_RESUMABLE, "1.0.0"))
                    .andExpect(status().isNoContent());

            verify(auditLogService).success(AuditLogActionEnum.FILE_UPLOAD_ABORT, "FILE", null, uploadUri,
                    "取消 TUS 上传", Map.of("scene", AuditLogSceneEnum.TUS.getValue()));
            verifyNoMoreInteractions(auditLogService);
        }

        @Test
        @DisplayName("tus 只写入错误状态码而未删除会话时记录取消失败及状态码")
        void handle_deleteMissingUpload_shouldAuditFailureWithStatus() throws Exception {
            String uploadUri = TusUploadConstant.DEFAULT_UPLOAD_URI + "/" + UUID.randomUUID();

            mockMvc.perform(delete(uploadUri).header(HttpHeader.TUS_RESUMABLE, "1.0.0"))
                    .andExpect(status().isNotFound());

            verify(auditLogService).fail(AuditLogActionEnum.FILE_UPLOAD_ABORT, "FILE", null, uploadUri,
                    "取消 TUS 上传失败", Map.of("scene", AuditLogSceneEnum.TUS.getValue(), "status", 404));
            verifyNoMoreInteractions(auditLogService);
        }

    }

    @Nested
    @DisplayName("真实 tus 服务的缓存目录不可用")
    class StorageUnavailableTest {

        @TempDir
        Path tempDir;

        private final TusUploadServiceManager serviceManager = new TusUploadServiceManager();

        private MockMvc mockMvc;

        private Path blockedPath;

        @BeforeEach
        void setUp() throws Exception {
            StorageSourceContextTestSupport.register("local", 1, new StubProxyTransferService(1));
            when(userStorageSourceService.checkCurrentUserPermission(
                    1, im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum.UPLOAD)).thenReturn(true);
            ShareAccessContext.setShareAccess("share", "/", 7);
            blockedPath = java.nio.file.Files.writeString(tempDir.resolve("tus"), "occupied");
            serviceManager.refresh(blockedPath.toString(), 60000L, 1048576L);
            when(tusUploadServiceManager.currentService()).thenAnswer(invocation -> serviceManager.currentService());
            mockMvc = MockMvcBuilders.standaloneSetup(createController())
                    .setControllerAdvice(new GlobalExceptionHandler()).build();
        }

        @Test
        @DisplayName("创建上传会话失败时返回通用提示，不向上传者暴露服务器路径")
        void handle_postStorageUnavailable_shouldHideServerPath() throws Exception {
            MockHttpServletResponse response = mockMvc.perform(post(TusUploadConstant.DEFAULT_UPLOAD_URI)
                            .header(HttpHeader.TUS_RESUMABLE, "1.0.0")
                            .header(HttpHeader.UPLOAD_LENGTH, 3)
                            .header(HttpHeader.UPLOAD_METADATA,
                                    postRequest("local", "/docs/", "a.txt").getHeader(HttpHeader.UPLOAD_METADATA)))
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.code").value(ErrorCode.SYSTEM_TUS_STORAGE_UNAVAILABLE.getCode()))
                    .andReturn().getResponse();

            String body = response.getContentAsString(StandardCharsets.UTF_8);
            assertFalse(body.contains(tempDir.toString()), body);
        }

    }

    @Nested
    @DisplayName("真实 tus 服务的完成请求")
    class CompletionRequestTest {

        @TempDir
        Path storagePath;

        private final TusUploadServiceManager serviceManager = new TusUploadServiceManager();

        private final StubProxyTransferService fileService = new StubProxyTransferService(1);

        private TusUploadController controller;

        private MockMvc mockMvc;

        @BeforeEach
        void setUp() {
            StorageSourceContextTestSupport.register("local", 1, fileService);
            when(userStorageSourceService.checkCurrentUserPermission(
                    1, im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum.UPLOAD)).thenReturn(true);
            ShareAccessContext.setShareAccess("share", "/", 7);
            serviceManager.refresh(storagePath.toString(), 60000L, 1048576L);
            when(tusUploadServiceManager.currentService()).thenAnswer(invocation -> serviceManager.currentService());
            controller = createController();
            mockMvc = MockMvcBuilders.standaloneSetup(controller)
                    .setControllerAdvice(new GlobalExceptionHandler()).build();
        }

        @Test
        @DisplayName("声明由完成请求写入的会话在最后一个 PATCH 只保存数据，完成请求写入数据并返回最终文件名")
        void complete_sessionCompletedByRequest_shouldWriteOnCompletionRequest() throws Exception {
            String uploadUri = createUpload(Map.of(TusUploadConstant.META_COMPLETION, TusUploadConstant.COMPLETION_BY_REQUEST));
            AtomicReference<String> writtenContent = new AtomicReference<>();
            when(fileOperationOrchestrator.uploadFileWithConflictStrategy(same(fileService), eq("/docs/"),
                    eq("a.txt"), eq(UploadConflictStrategyEnum.OVERWRITE), eq(3L), any()))
                    .thenAnswer(invocation -> {
                        UploadConflictDecision decision = UploadConflictDecision.upload("/docs/", "a.txt", "a(1).txt");
                        ThrowingFunction<UploadConflictDecision, InputStream> content = invocation.getArgument(5);
                        try (InputStream inputStream = content.applyWithException(decision)) {
                            writtenContent.set(new String(inputStream.readAllBytes(), StandardCharsets.UTF_8));
                        }
                        return decision;
                    });

            patchUpload(uploadUri, "abc");
            verifyNoInteractions(fileOperationOrchestrator);

            MockHttpServletRequest completionRequest = mockMvc.perform(post(uploadUri + "/completion"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(AjaxJson.CODE_SUCCESS))
                    .andExpect(jsonPath("$.data.name").value("a(1).txt"))
                    .andExpect(jsonPath("$.data.skipped").value(false))
                    .andReturn().getRequest();

            assertEquals("abc", writtenContent.get());
            assertEquals(Boolean.TRUE, completionRequest.getAttribute(
                    AbstractProxyTransferService.REQUEST_ATTRIBUTE_PROXY_UPLOAD_LIMITED));
            assertNull(serviceManager.currentService().getUploadInfo(uploadUri, "7"));
        }

        @ParameterizedTest
        @CsvSource({"1024, false", "62914560, false", "262144, true"})
        @DisplayName("tus 缓存文件支持 OSS 非分块上传及服务端失败后的 SDK 重试，内容保持完整")
        void complete_ossUpload_replaysFileForSdk(int size, boolean retry) throws Exception {
            serviceManager.refresh(storagePath.toString(), 60000L, (long) size);
            byte[] content = new byte[size];
            new Random(862).nextBytes(content);
            Path expected = Files.write(storagePath.resolve("expected.bin"), content);
            Path received = storagePath.resolve("received.bin");
            AtomicInteger attempts = new AtomicInteger();
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                try (exchange; OutputStream output = Files.newOutputStream(received)) {
                    exchange.getRequestBody().transferTo(output);
                    boolean fail = attempts.incrementAndGet() == 1 && retry;
                    exchange.sendResponseHeaders(fail ? 500 : 200, -1);
                }
            });
            server.start();
            try (S3Client client = S3Client.builder()
                    .region(Region.of("oss"))
                    .endpointOverride(URI.create("http://127.0.0.1:" + server.getAddress().getPort()))
                    .credentialsProvider(StaticCredentialsProvider.create(
                            AwsBasicCredentials.create("test-ak", "test-sk")))
                    .httpClientBuilder(S3ProxyHttpClients.builder(ProxyConfig.disabled()))
                    .overrideConfiguration(config -> config.apiCallTimeout(Duration.ofSeconds(15)))
                    .serviceConfiguration(S3Configuration.builder().chunkedEncodingEnabled(false).build())
                    .build()) {
                when(fileOperationOrchestrator.uploadFileWithConflictStrategy(same(fileService), eq("/docs/"),
                        eq("a.txt"), eq(UploadConflictStrategyEnum.OVERWRITE), eq((long) size), any()))
                        .thenAnswer(invocation -> {
                            UploadConflictDecision decision = UploadConflictDecision.upload("/docs/", "a.txt", "a.txt");
                            ThrowingFunction<UploadConflictDecision, InputStream> uploaded = invocation.getArgument(5);
                            try (InputStream input = uploaded.applyWithException(decision)) {
                                client.putObject(PutObjectRequest.builder().bucket("test-bucket").key("docs/a.txt").build(),
                                        RequestBody.fromInputStream(input, size));
                            }
                            return decision;
                        });
                String uploadUri = createUpload(Map.of(TusUploadConstant.META_COMPLETION,
                        TusUploadConstant.COMPLETION_BY_REQUEST), size);
                patchUpload(uploadUri, content);

                mockMvc.perform(post(uploadUri + "/completion"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value(AjaxJson.CODE_SUCCESS));

                assertEquals(retry ? 2 : 1, attempts.get());
                assertEquals(-1L, Files.mismatch(expected, received));
                assertNull(serviceManager.currentService().getUploadInfo(uploadUri, "7"));
            } finally {
                server.stop(0);
            }
        }

        @Test
        @DisplayName("会话写入后重复完成请求返回保留的结果，不再次写入")
        void complete_repeatedRequest_shouldReturnRetainedResult() throws Exception {
            String uploadUri = createUpload(Map.of(TusUploadConstant.META_COMPLETION, TusUploadConstant.COMPLETION_BY_REQUEST));
            when(fileOperationOrchestrator.uploadFileWithConflictStrategy(same(fileService), eq("/docs/"),
                    eq("a.txt"), eq(UploadConflictStrategyEnum.OVERWRITE), eq(3L), any()))
                    .thenReturn(UploadConflictDecision.upload("/docs/", "a.txt", "a.txt"));
            patchUpload(uploadUri, "abc");
            mockMvc.perform(post(uploadUri + "/completion")).andExpect(jsonPath("$.code").value(AjaxJson.CODE_SUCCESS));

            mockMvc.perform(post(uploadUri + "/completion"))
                    .andExpect(jsonPath("$.code").value(AjaxJson.CODE_SUCCESS))
                    .andExpect(jsonPath("$.data.name").value("a.txt"));

            verify(fileOperationOrchestrator).uploadFileWithConflictStrategy(same(fileService), eq("/docs/"),
                    eq("a.txt"), eq(UploadConflictStrategyEnum.OVERWRITE), eq(3L), any());
        }

        @Test
        @DisplayName("客户端在转存期间断开时写出结果失败不抛出异常，重试的完成请求取得保留的结果")
        void complete_clientDisconnected_shouldKeepResultForRetry() throws Exception {
            String uploadUri = createUpload(Map.of(TusUploadConstant.META_COMPLETION, TusUploadConstant.COMPLETION_BY_REQUEST));
            when(fileOperationOrchestrator.uploadFileWithConflictStrategy(same(fileService), eq("/docs/"),
                    eq("a.txt"), eq(UploadConflictStrategyEnum.OVERWRITE), eq(3L), any()))
                    .thenReturn(UploadConflictDecision.upload("/docs/", "a.txt", "a.txt"));
            patchUpload(uploadUri, "abc");
            MockHttpServletResponse disconnected = new MockHttpServletResponse() {

                @Override
                public ServletOutputStream getOutputStream() {
                    return new DisconnectedOutputStream();
                }

            };

            controller.complete(uploadUri.substring(uploadUri.lastIndexOf('/') + 1), new MockHttpServletRequest(),
                    disconnected);

            mockMvc.perform(post(uploadUri + "/completion"))
                    .andExpect(jsonPath("$.code").value(AjaxJson.CODE_SUCCESS))
                    .andExpect(jsonPath("$.data.name").value("a.txt"));
        }

        @Test
        @DisplayName("数据未传完时完成请求返回错误且不写入")
        void complete_sessionInProgress_shouldReturnErrorWithoutWriting() throws Exception {
            String uploadUri = createUpload(Map.of(TusUploadConstant.META_COMPLETION, TusUploadConstant.COMPLETION_BY_REQUEST));

            mockMvc.perform(post(uploadUri + "/completion"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(ErrorCode.BIZ_UPLOAD_FILE_ERROR.getCode()))
                    .andExpect(jsonPath("$.msg").value("文件数据尚未全部上传"));

            verifyNoInteractions(fileOperationOrchestrator);
        }

        @Test
        @DisplayName("会话不存在时完成请求返回会话失效")
        void complete_missingSession_shouldReturnSessionExpired() throws Exception {
            mockMvc.perform(post(TusUploadConstant.DEFAULT_UPLOAD_URI + "/" + UUID.randomUUID() + "/completion"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(ErrorCode.BIZ_UPLOAD_SESSION_EXPIRED.getCode()));
        }

        @Test
        @DisplayName("写入时目标已存在，完成请求返回冲突错误码并删除会话")
        void complete_lateConflict_shouldReturnConflictCodeAndDeleteSession() throws Exception {
            String uploadUri = createUpload(Map.of(TusUploadConstant.META_COMPLETION, TusUploadConstant.COMPLETION_BY_REQUEST,
                    TusUploadConstant.META_CONFLICT_STRATEGY, "failOnExist"));
            when(fileOperationOrchestrator.uploadFileWithConflictStrategy(same(fileService), eq("/docs/"),
                    eq("a.txt"), eq(UploadConflictStrategyEnum.FAIL_ON_EXIST), eq(3L), any()))
                    .thenThrow(new BizException(ErrorCode.BIZ_FILE_ALREADY_EXIST));
            patchUpload(uploadUri, "abc");

            mockMvc.perform(post(uploadUri + "/completion"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(ErrorCode.BIZ_FILE_ALREADY_EXIST.getCode()));

            assertNull(serviceManager.currentService().getUploadInfo(uploadUri, "7"));
        }

        @Test
        @DisplayName("未声明完成方式的会话仍在最后一个 PATCH 中写入")
        void handle_patchCompletesUndeclaredSession_shouldWriteInPatch() throws Exception {
            String uploadUri = createUpload(Map.of());
            when(fileOperationOrchestrator.uploadFileWithConflictStrategy(same(fileService), eq("/docs/"),
                    eq("a.txt"), eq(UploadConflictStrategyEnum.OVERWRITE), eq(3L), any()))
                    .thenReturn(UploadConflictDecision.upload("/docs/", "a.txt", "a.txt"));

            patchUpload(uploadUri, "abc");

            verify(fileOperationOrchestrator).uploadFileWithConflictStrategy(same(fileService), eq("/docs/"),
                    eq("a.txt"), eq(UploadConflictStrategyEnum.OVERWRITE), eq(3L), any());
            assertNull(serviceManager.currentService().getUploadInfo(uploadUri, "7"));
        }

        @Test
        @DisplayName("未声明完成方式的会话在数据未传完的 PATCH 中不写入")
        void handle_patchWithPartialData_shouldNotWrite() throws Exception {
            String uploadUri = createUpload(Map.of());

            patchUpload(uploadUri, "a");

            verifyNoInteractions(fileOperationOrchestrator);
            assertEquals(1L, serviceManager.currentService().getUploadInfo(uploadUri, "7").getOffset());
        }

        private String createUpload(Map<String, String> extraMetadata) throws Exception {
            return createUpload(extraMetadata, 3);
        }

        private String createUpload(Map<String, String> extraMetadata, long size) throws Exception {
            Map<String, String> values = new java.util.LinkedHashMap<>(Map.of(
                    TusUploadConstant.META_STORAGE_KEY, "local",
                    TusUploadConstant.META_PATH, "/docs/",
                    TusUploadConstant.META_FILENAME, "a.txt"));
            values.putAll(extraMetadata);
            String location = mockMvc.perform(post(TusUploadConstant.DEFAULT_UPLOAD_URI)
                            .header(HttpHeader.TUS_RESUMABLE, "1.0.0")
                            .header(HttpHeader.UPLOAD_LENGTH, size)
                            .header(HttpHeader.UPLOAD_METADATA, metadata(values)))
                    .andExpect(status().isCreated())
                    .andReturn().getResponse().getHeader("Location");
            return URI.create(location).getPath();
        }

        private void patchUpload(String uploadUri, String content) throws Exception {
            patchUpload(uploadUri, content.getBytes(StandardCharsets.UTF_8));
        }

        private void patchUpload(String uploadUri, byte[] content) throws Exception {
            mockMvc.perform(patch(uploadUri)
                            .header(HttpHeader.TUS_RESUMABLE, "1.0.0")
                            .header(HttpHeader.UPLOAD_OFFSET, 0)
                            .contentType("application/offset+octet-stream")
                            .content(content))
                    .andExpect(status().isNoContent());
        }

    }

    /**
     * 客户端已断开连接的响应输出流，写入时抛出 IOException.
     */
    private static class DisconnectedOutputStream extends ServletOutputStream {

        @Override
        public void write(int b) throws IOException {
            throw new IOException("Broken pipe");
        }

        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public void setWriteListener(WriteListener writeListener) {
        }

    }

    @Nested
    @DisplayName("上传会话被其他请求锁定")
    class LockedSessionTest {

        private MockMvc mockMvc;

        @BeforeEach
        void setUp() throws Exception {
            when(tusUploadServiceManager.currentService()).thenReturn(tusFileUploadService);
            when(tusFileUploadService.getUploadInfo("/api/tus/upload/session-locked", "7"))
                    .thenThrow(new UploadAlreadyLockedException("The upload /api/tus/upload/session-locked is already locked"));
            ShareAccessContext.setShareAccess("share", "/", 7);
            mockMvc = MockMvcBuilders.standaloneSetup(createController())
                    .setControllerAdvice(new GlobalExceptionHandler()).build();
        }

        @Test
        @DisplayName("PATCH 前读取会话等待锁超时时返回 423，客户端按 tus 协议重试")
        void handle_patchWhileSessionLocked_shouldReturnLocked() throws Exception {
            mockMvc.perform(patch("/api/tus/upload/session-locked")
                            .header(HttpHeader.TUS_RESUMABLE, "1.0.0")
                            .header(HttpHeader.UPLOAD_OFFSET, 0)
                            .contentType("application/offset+octet-stream")
                            .content(new byte[1]))
                    .andExpect(status().isLocked());

            verify(tusFileUploadService, never()).process(any(), any(), any());
        }

        @Test
        @DisplayName("完成请求读取会话等待锁超时时返回错误且不写入")
        void complete_whileSessionLocked_shouldReturnErrorWithoutWriting() throws Exception {
            mockMvc.perform(post("/api/tus/upload/session-locked/completion"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(ErrorCode.BIZ_UPLOAD_FILE_ERROR.getCode()))
                    .andExpect(jsonPath("$.msg").value("上传会话暂时无法访问，请稍后重试"));

            verifyNoInteractions(fileOperationOrchestrator);
        }

    }

    private TusUploadController createController() {
        ActiveContentSecurityService securityService = new ActiveContentSecurityService();
        ReflectionTestUtils.setField(securityService, "userStorageSourceService", userStorageSourceService);
        return new TusUploadController(tusUploadServiceManager, fileOperationOrchestrator, userStorageSourceService,
                securityService, uploadRules, auditLogService);
    }

    private MockHttpServletRequest postRequest(String storageKey, String path, String filename) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", TusUploadConstant.DEFAULT_UPLOAD_URI);
        request.addHeader(HttpHeader.UPLOAD_METADATA, metadata(Map.of(
                TusUploadConstant.META_STORAGE_KEY, storageKey,
                TusUploadConstant.META_PATH, path,
                TusUploadConstant.META_FILENAME, filename)));
        return request;
    }

    private UploadInfo uploadInfo(String encodedMetadata, Long offset, Long length) {
        UploadInfo uploadInfo = new UploadInfo();
        uploadInfo.setEncodedMetadata(encodedMetadata);
        uploadInfo.setOffset(offset);
        uploadInfo.setLength(length);
        return uploadInfo;
    }

    private String metadata(Map<String, String> values) {
        return values.entrySet().stream()
                .map(entry -> entry.getKey() + " " + Base64.getEncoder().encodeToString(entry.getValue().getBytes(StandardCharsets.UTF_8)))
                .reduce((first, second) -> first + "," + second)
                .orElse("");
    }

    private static class StubProxyTransferService extends AbstractProxyTransferService<ProxyTransferParam> {

        private Integer currentProxyUploadLimitSpeed = 0;

        StubProxyTransferService(Integer storageId) {
            this.storageId = storageId;
        }

        @Override
        public String getCurrentUserBasePath() {
            return "/base";
        }

        @Override
        public Integer resolveCurrentProxyUploadLimitSpeed() {
            return currentProxyUploadLimitSpeed;
        }

        @Override
        public void uploadFile(String pathAndName, InputStream inputStream, Long size) {
        }

        @Override
        public org.springframework.http.ResponseEntity<org.springframework.core.io.Resource> downloadToStream(String pathAndName) {
            return null;
        }

        @Override
        public void init() {
        }

        @Override
        public StorageSourceMetadata getStorageSourceMetadata() {
            return new StorageSourceMetadata();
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
        public String getDownloadUrl(String pathAndName) {
            return null;
        }

        @Override
        public StorageTypeEnum getStorageTypeEnum() {
            return StorageTypeEnum.LOCAL;
        }

    }

}