package im.zhaojun.zfile.module.storage.controller.proxy;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.model.enums.AuditLogSceneEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.UploadConflictStrategyEnum;
import im.zhaojun.zfile.module.storage.model.param.IStorageParam;
import im.zhaojun.zfile.module.storage.model.param.ProxyTransferParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.model.result.UploadConflictDecision;
import im.zhaojun.zfile.module.storage.service.FileOperationOrchestrator;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService;
import im.zhaojun.zfile.module.storage.service.query.StorageSourceResolver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.stubbing.Answer;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.util.function.ThrowingFunction;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.HandlerMapping;

import java.io.FilterInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link ProxyUploadController} 单元测试。
 *
 * @author zhaojun
 */
@DisplayName("ProxyUploadController 单元测试")
class ProxyUploadControllerTest {

    private final StubStorageSourceResolver storageSourceResolver = new StubStorageSourceResolver();

    private final AuditLogService auditLogService = mock(AuditLogService.class);

    private final FileOperationOrchestrator fileOperationOrchestrator = mock(FileOperationOrchestrator.class);

    private final ProxyUploadController controller =
            new ProxyUploadController(storageSourceResolver, auditLogService, fileOperationOrchestrator);

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Nested
    @DisplayName("upload")
    class UploadTest {

        @Test
        @DisplayName("multipart/form-data 请求应被拒绝")
        void upload_multipartRequest_shouldThrowBizException() {
            MockHttpServletRequest request = prepareRequest("/file/upload/local/docs/a.txt", new byte[0]);
            request.setContentType(MediaType.MULTIPART_FORM_DATA_VALUE + "; boundary=demo");

            BizException exception = assertThrows(BizException.class,
                    () -> controller.upload(request, "local", null, null));

            assertEquals("代理上传入口不再支持 multipart/form-data，请使用 tus 或 application/octet-stream 上传.",
                    exception.getMessage());
            ArgumentCaptor<Object> detailCaptor = ArgumentCaptor.forClass(Object.class);
            verify(auditLogService).fail(eq(AuditLogActionEnum.FILE_UPLOAD),
                    eq("FILE"),
                    isNull(),
                    eq("docs/a.txt"),
                    eq("代理上传文件失败"),
                    detailCaptor.capture());
            @SuppressWarnings("unchecked")
            Map<String, Object> detail = (Map<String, Object>) detailCaptor.getValue();
            assertEquals("local", detail.get("storageKey"));
            assertEquals("docs/a.txt", detail.get("pathAndName"));
            assertEquals(0L, detail.get("contentLength"));
            assertEquals("代理上传入口不再支持 multipart/form-data，请使用 tus 或 application/octet-stream 上传.",
                    detail.get("message"));
        }

        @Test
        @DisplayName("缺少 Content-Length 时应拒绝上传")
        void upload_emptyBody_shouldThrowBizException() {
            MockHttpServletRequest request = prepareRequest("/file/upload/local/docs/a.txt", new byte[0]);

            BizException exception = assertThrows(BizException.class,
                    () -> controller.upload(request, "local", null, null));

            assertEquals("代理上传请求体不能为空，且必须携带 Content-Length.", exception.getMessage());
            ArgumentCaptor<Object> detailCaptor = ArgumentCaptor.forClass(Object.class);
            verify(auditLogService).fail(eq(AuditLogActionEnum.FILE_UPLOAD),
                    eq("FILE"),
                    isNull(),
                    eq("docs/a.txt"),
                    eq("代理上传文件失败"),
                    detailCaptor.capture());
            @SuppressWarnings("unchecked")
            Map<String, Object> detail = (Map<String, Object>) detailCaptor.getValue();
            assertEquals("local", detail.get("storageKey"));
            assertEquals("docs/a.txt", detail.get("pathAndName"));
            assertEquals(0L, detail.get("contentLength"));
            assertEquals("代理上传请求体不能为空，且必须携带 Content-Length.", detail.get("message"));
        }

        @Test
        @DisplayName("非代理传输存储源应返回错误结果")
        void upload_notProxyTransferService_shouldReturnError() throws Exception {
            storageSourceResolver.register("local", new DummyBaseFileService());
            MockHttpServletRequest request = prepareRequest("/file/upload/local/docs/a.txt", "abc".getBytes(StandardCharsets.UTF_8));

            BizException exception = assertThrows(BizException.class,
                    () -> controller.upload(request, "local", null, null));

            assertEquals(ErrorCode.BIZ_STORAGE_NOT_SUPPORT_OPERATION.getCode(), exception.getCode());
            assertEquals("存储类型异常，不支持上传.", exception.getMessage());
            ArgumentCaptor<Object> detailCaptor = ArgumentCaptor.forClass(Object.class);
            verify(auditLogService).fail(eq(AuditLogActionEnum.FILE_UPLOAD),
                    eq("FILE"),
                    isNull(),
                    eq("docs/a.txt"),
                    eq("代理上传文件失败"),
                    detailCaptor.capture());
            @SuppressWarnings("unchecked")
            Map<String, Object> detail = (Map<String, Object>) detailCaptor.getValue();
            assertEquals("local", detail.get("storageKey"));
            assertEquals("docs/a.txt", detail.get("pathAndName"));
            assertEquals(3L, detail.get("contentLength"));
            assertEquals("存储类型异常，不支持上传.", detail.get("message"));
        }

        @Test
        @DisplayName("按提取路径交给写入流程，写入时使用请求体并标记已限速，记录成功审计")
        void upload_proxyTransfer_shouldWriteExtractedPathAndAudit() throws Exception {
            StubProxyTransferService fileService = new StubProxyTransferService();
            storageSourceResolver.register("local", fileService);
            MockHttpServletRequest request = prepareRequest("/file/upload/local/docs/a.txt", "abc".getBytes(StandardCharsets.UTF_8));
            WriteAnswer write = new WriteAnswer("a.txt", null);
            when(fileOperationOrchestrator.uploadFileWithConflictStrategy(same(fileService), eq("docs"),
                    eq("a.txt"), eq(UploadConflictStrategyEnum.OVERWRITE), eq(3L), any())).thenAnswer(write);

            AjaxJson<?> result = controller.upload(request, "local", null, null);

            assertEquals(AjaxJson.CODE_SUCCESS, result.getCode());
            assertEquals("abc", new String(write.content, StandardCharsets.UTF_8));
            assertEquals(Boolean.TRUE, request.getAttribute(AbstractProxyTransferService.REQUEST_ATTRIBUTE_PROXY_UPLOAD_LIMITED));
            ArgumentCaptor<Object> detailCaptor = ArgumentCaptor.forClass(Object.class);
            verify(auditLogService).success(eq(AuditLogActionEnum.FILE_UPLOAD),
                    eq("FILE"),
                    isNull(),
                    eq("docs/a.txt"),
                    eq("代理上传文件成功"),
                    detailCaptor.capture());
            @SuppressWarnings("unchecked")
            Map<String, Object> detail = (Map<String, Object>) detailCaptor.getValue();
            assertEquals("local", detail.get("storageKey"));
            assertEquals("docs/a.txt", detail.get("pathAndName"));
            assertEquals(3L, detail.get("contentLength"));
            assertEquals(AuditLogSceneEnum.PROXY_UPLOAD.getValue(), detail.get("scene"));
        }

        @Test
        @DisplayName("隐藏文件名参数应追加到提取路径并使用限速包装流")
        void upload_filenameParam_shouldAppendFilenameAndWrapStream() throws Exception {
            StubProxyTransferService fileService = new StubProxyTransferService();
            fileService.wrapInputStream = true;
            storageSourceResolver.register("local", fileService);
            MockHttpServletRequest request = prepareRequest("/file/upload/local/docs", "abc".getBytes(StandardCharsets.UTF_8));
            WriteAnswer write = new WriteAnswer(".hidden", null);
            when(fileOperationOrchestrator.uploadFileWithConflictStrategy(same(fileService), eq("docs"),
                    eq(".hidden"), eq(UploadConflictStrategyEnum.OVERWRITE), eq(3L), any())).thenAnswer(write);

            AjaxJson<?> result = controller.upload(request, "local", ".hidden", null);

            assertEquals(AjaxJson.CODE_SUCCESS, result.getCode());
            assertSame(fileService.wrappedInputStream, write.inputStream);
        }

        @Test
        @DisplayName("写入目标改名后成功时审计资源名为最终写入路径")
        void upload_renamedTarget_shouldAuditFinalPath() throws Exception {
            StubProxyTransferService fileService = new StubProxyTransferService();
            storageSourceResolver.register("local", fileService);
            MockHttpServletRequest request = prepareRequest("/file/upload/local/docs/a.txt", "abc".getBytes(StandardCharsets.UTF_8));
            when(fileOperationOrchestrator.uploadFileWithConflictStrategy(same(fileService), eq("docs"),
                    eq("a.txt"), eq(UploadConflictStrategyEnum.RENAME), eq(3L), any()))
                    .thenAnswer(new WriteAnswer("a(1).txt", null));

            controller.upload(request, "local", null, "rename");

            verify(auditLogService).success(eq(AuditLogActionEnum.FILE_UPLOAD), eq("FILE"), isNull(),
                    eq("docs/a(1).txt"), eq("代理上传文件成功"), any());
        }

        @ParameterizedTest
        @CsvSource(value = {"true, docs/a(1).txt", "false, docs/a.txt"})
        @DisplayName("写入流程失败时原样抛出，审计资源名为失败前已确定的写入路径，未确定时为请求路径")
        void upload_writeFailed_shouldAuditPathKnownBeforeFailure(boolean targetResolved, String expectedResourceName)
                throws Exception {
            StubProxyTransferService fileService = new StubProxyTransferService();
            storageSourceResolver.register("local", fileService);
            MockHttpServletRequest request = prepareRequest("/file/upload/local/docs/a.txt", "abc".getBytes(StandardCharsets.UTF_8));
            RuntimeException failure = new RuntimeException("写入失败");
            when(fileOperationOrchestrator.uploadFileWithConflictStrategy(same(fileService), eq("docs"),
                    eq("a.txt"), eq(UploadConflictStrategyEnum.RENAME), eq(3L), any()))
                    .thenAnswer(targetResolved ? new WriteAnswer("a(1).txt", failure) : invocation -> {
                        throw failure;
                    });

            RuntimeException exception = assertThrows(RuntimeException.class,
                    () -> controller.upload(request, "local", null, "rename"));

            assertSame(failure, exception);
            ArgumentCaptor<Object> detailCaptor = ArgumentCaptor.forClass(Object.class);
            verify(auditLogService).fail(eq(AuditLogActionEnum.FILE_UPLOAD), eq("FILE"), isNull(),
                    eq(expectedResourceName), eq("代理上传文件失败"), detailCaptor.capture());
            @SuppressWarnings("unchecked")
            Map<String, Object> detail = (Map<String, Object>) detailCaptor.getValue();
            assertEquals("docs/a.txt", detail.get("pathAndName"));
            assertEquals("写入失败", detail.get("message"));
        }

    }

    private MockHttpServletRequest prepareRequest(String pathWithinHandlerMapping, byte[] content) {
        MockHttpServletRequest request = new MockHttpServletRequest("PUT", pathWithinHandlerMapping);
        request.setContent(content);
        request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/file/upload/{storageKey}/**");
        request.setAttribute(HandlerMapping.PATH_WITHIN_HANDLER_MAPPING_ATTRIBUTE, pathWithinHandlerMapping);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request, new MockHttpServletResponse()));
        return request;
    }

    private static class StubStorageSourceResolver extends StorageSourceResolver {

        private final Map<String, AbstractBaseFileService<?>> serviceMap = new HashMap<>();

        @Override
        public AbstractBaseFileService<?> getByStorageKey(String storageKey) {
            return serviceMap.get(storageKey);
        }

        void register(String storageKey, AbstractBaseFileService<?> fileService) {
            serviceMap.put(storageKey, fileService);
        }

    }

    /**
     * 按指定最终文件名打开上传内容并读完，可在读完后抛出写入失败。
     */
    private static class WriteAnswer implements Answer<UploadConflictDecision> {

        private final String finalName;

        private final RuntimeException failure;

        private InputStream inputStream;

        private byte[] content;

        WriteAnswer(String finalName, RuntimeException failure) {
            this.finalName = finalName;
            this.failure = failure;
        }

        @Override
        public UploadConflictDecision answer(InvocationOnMock invocation) throws Throwable {
            UploadConflictDecision decision = UploadConflictDecision.upload(invocation.getArgument(1),
                    invocation.getArgument(2), finalName);
            ThrowingFunction<UploadConflictDecision, InputStream> opener = invocation.getArgument(5);
            try (InputStream opened = opener.applyWithException(decision)) {
                inputStream = opened;
                content = opened.readAllBytes();
            }
            if (failure != null) {
                throw failure;
            }
            return decision;
        }

    }

    private static class StubProxyTransferService extends AbstractProxyTransferService<ProxyTransferParam> {

        private boolean wrapInputStream;

        private InputStream wrappedInputStream;

        @Override
        public InputStream wrapProxyUploadInputStream(InputStream inputStream) {
            if (!wrapInputStream) {
                return inputStream;
            }
            wrappedInputStream = new FilterInputStream(inputStream) {
            };
            return wrappedInputStream;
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

    private static class DummyBaseFileService extends AbstractBaseFileService<IStorageParam> {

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