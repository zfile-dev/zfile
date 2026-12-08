package im.zhaojun.zfile.module.storage.controller.proxy;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.util.container.ContainerEnvDetector;
import im.zhaojun.zfile.core.exception.biz.FilePathSecurityBizException;
import im.zhaojun.zfile.core.exception.core.ErrorPageBizException;
import im.zhaojun.zfile.core.exception.status.NotFoundAccessException;
import im.zhaojun.zfile.module.storage.extension.FileAccessRules;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.MicrosoftCloudEnum;
import im.zhaojun.zfile.module.storage.util.ProxyDownloadUrlUtils;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.MicrosoftDriveParam;
import im.zhaojun.zfile.module.storage.model.param.OptionalProxyTransferParam;
import im.zhaojun.zfile.module.storage.model.param.ProxyTransferParam;
import im.zhaojun.zfile.module.storage.model.param.WebdavParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.base.AbstractMicrosoftDriveService;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService;
import im.zhaojun.zfile.module.storage.service.query.StorageSourceResolver;
import im.zhaojun.zfile.module.storage.service.impl.WebdavServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.io.TempDir;
import im.zhaojun.zfile.core.net.rest.throttle.UnlimitedTransferRateLimiter;
import im.zhaojun.zfile.module.storage.service.impl.LocalServiceImpl;
import im.zhaojun.zfile.module.storage.model.param.LocalParam;
import im.zhaojun.zfile.module.storage.service.ActiveContentSecurityService;
import im.zhaojun.zfile.module.storage.testutil.SignatureKeyTestSupport;
import im.zhaojun.zfile.testutil.SpringUtilTestSupport;
import im.zhaojun.zfile.module.storage.model.param.IStorageParam;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import java.nio.file.Path;
import java.nio.file.Files;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.HandlerMapping;

import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * {@link ProxyDownloadController} 控制器测试。
 *
 * @author zhaojun
 */
@DisplayName("ProxyDownloadController 控制器测试")
class ProxyDownloadControllerTest {

    @TempDir
    private Path downloadDirectory;

    private final Object previousBeanFactory = SpringUtilTestSupport.install(new UnlimitedTransferRateLimiter());

    private final SignatureKeyTestSupport.Restore signatureKey =
            SignatureKeyTestSupport.use(SignatureKeyTestSupport.fixedKeyConfigService());

    private final StubStorageSourceResolver storageSourceResolver = new StubStorageSourceResolver();

    private final StubFileAccessRules fileAccessRules = new StubFileAccessRules();

    private final ProxyDownloadController controller = new ProxyDownloadController(event -> {
    }, systemConfigService(), storageSourceResolver, fileAccessRules);

    @AfterEach
    void tearDown() {
        signatureKey.close();
        RequestContextHolder.resetRequestAttributes();
        SpringUtilTestSupport.restore(previousBeanFactory);
    }

    @ParameterizedTest
    @CsvSource({"GET,true,,200,false", "GET,false,,200,false", "HEAD,true,,200,false", "HEAD,false,,200,false",
            "GET,true,bytes=0-3,206,false", "GET,false,bytes=0-3,206,false", "GET,true,,200,true"})
    @DisplayName("单次附件下载不改变存储源预览配置，支持 GET、HEAD 和 Range")
    void downAttachment_requestMode_preservesPreview(String method, boolean download, String range, int status, boolean forwarded) throws Exception {
        byte[] content = {0x50, 0x4b, 0x03, 0x04, 0x01, 0x02};
        Files.createDirectories(downloadDirectory.resolve("docs"));
        Files.write(downloadDirectory.resolve("docs/report.xlsx"), content);
        LocalParam param = new LocalParam();
        ReflectionTestUtils.setField(param, "filePath", downloadDirectory.toString());
        ReflectionTestUtils.setField(param, "enableRange", true);
        LocalServiceImpl local = new LocalServiceImpl();
        ReflectionTestUtils.setField(local, "activeContentSecurityService", new ActiveContentSecurityService());
        ReflectionTestUtils.setField(local, "containerEnvDetector", mock(ContainerEnvDetector.class));
        registerService("local", local, param);
        String signature = ProxyDownloadUrlUtils.generatorPermanentSignature(1, "docs/report.xlsx", 0, null);
        var mvc = MockMvcBuilders.standaloneSetup(controller).build();
        var request = MockMvcRequestBuilders.request(HttpMethod.valueOf(method), "/pd/local/docs/report.xlsx")
                .param("signature", signature).param("download", Boolean.toString(download));
        if (range != null) {
            request.header("Range", range);
        }
        if (forwarded) {
            request.requestAttr(im.zhaojun.zfile.core.util.RequestHolder.DOWNLOAD_ATTACHMENT_ATTRIBUTE, true);
            request.param("download", "true");
        }

        var response = mvc.perform(request).andReturn().getResponse();

        assertEquals(status, response.getStatus());
        assertEquals(download ? "application/octet-stream" : "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                response.getContentType());
        assertEquals(download ? "attachment" : "inline", ContentDisposition.parse(response.getHeader("Content-Disposition")).getType());
        assertEquals(download ? "nosniff" : null, response.getHeader("X-Content-Type-Options"));
        assertEquals(false, param.isProxyLinkForceDownload());
        if (method.equals("GET")) {
            assertArrayEquals(range == null ? content : new byte[] {0x50, 0x4b, 0x03, 0x04}, response.getContentAsByteArray());
        }
        if (range != null) {
            assertEquals("bytes 0-3/6", response.getHeader("Content-Range"));
        }
        var preview = mvc.perform(MockMvcRequestBuilders.get("/pd/local/docs/report.xlsx")
                .param("signature", signature)).andReturn().getResponse();
        assertEquals("inline", ContentDisposition.parse(preview.getHeader("Content-Disposition")).getType());
        assertNull(preview.getHeader("X-Content-Type-Options"));
    }

    @Nested
    @DisplayName("downAttachment")
    class DownAttachmentTest {

        @Test
        @DisplayName("存储源 key 不存在时应返回存储源不存在")
        void downAttachment_unknownStorageKey_throwStorageNotFound() {
            MockHttpServletRequest request = prepareRequest("/pd/missing/docs/a.txt");

            NotFoundAccessException exception = assertThrows(NotFoundAccessException.class,
                    () -> controller.downAttachment("missing", null, null, request));

            assertEquals(ErrorCode.BIZ_STORAGE_NOT_FOUND.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("可选代理下载关闭时应拒绝访问")
        void downAttachment_optionalProxyDisabled_throwUnsupported() throws Exception {
            StubOptionalProxyTransferService fileService = new StubOptionalProxyTransferService();
            OptionalProxyTransferParam param = new OptionalProxyTransferParam();
            ReflectionTestUtils.setField(param, "enableProxyDownload", false);
            registerService("local", fileService, param);

            MockHttpServletRequest request = prepareRequest("/pd/local/docs/a.txt");

            ErrorPageBizException exception = assertThrows(ErrorPageBizException.class,
                    () -> controller.downAttachment("local", null, null, request));

            assertEquals(ErrorCode.BIZ_UNSUPPORTED_PROXY_DOWNLOAD.getCode(), exception.getCode());
            assertEquals(0, fileService.downloadCallCount);
        }

        @Test
        @DisplayName("可选代理下载开启但缺少签名时应拒绝访问")
        void downAttachment_optionalProxyEnabledMissingSignature_throwInvalidSignature() {
            StubOptionalProxyTransferService fileService = new StubOptionalProxyTransferService();
            OptionalProxyTransferParam param = new OptionalProxyTransferParam();
            ReflectionTestUtils.setField(param, "enableProxyDownload", true);
            registerService("local", fileService, param);

            MockHttpServletRequest request = prepareRequest("/pd/local/docs/a.txt");

            ErrorPageBizException exception = assertThrows(ErrorPageBizException.class,
                    () -> controller.downAttachment("local", null, null, request));

            assertEquals(ErrorCode.BIZ_INVALID_SIGNATURE.getCode(), exception.getCode());
            assertEquals(0, fileService.downloadCallCount);
        }

        @Test
        @DisplayName("可选代理下载开启且永久签名有效时应允许访问")
        void downAttachment_optionalProxyEnabledPermanentSignature_returnResponse() throws Exception {
            StubOptionalProxyTransferService fileService = new StubOptionalProxyTransferService();
            OptionalProxyTransferParam param = new OptionalProxyTransferParam();
            ReflectionTestUtils.setField(param, "enableProxyDownload", true);
            registerService("local", fileService, param);

            String signature = ProxyDownloadUrlUtils.generatorPermanentSignature(1, "docs/a.txt", 0, null);
            MockHttpServletRequest request = prepareRequest("/pd/local/docs/a.txt");

            ResponseEntity<Resource> responseEntity = controller.downAttachment("local", signature, null, request);

            assertSame(fileService.responseEntity, responseEntity);
            assertEquals(1, fileService.downloadCallCount);
            assertEquals("docs/a.txt", fileService.lastDownloadPath);
        }

        @Test
        @DisplayName("配置加速域名时应拒绝服务端代理下载入口")
        void downAttachment_proxyDomainConfigured_throwUnsupported() throws Exception {
            StubProxyTransferService fileService = new StubProxyTransferService();
            ProxyTransferParam param = new ProxyTransferParam();
            ReflectionTestUtils.setField(param, "domain", "https://cdn.example.com");
            registerService("local", fileService, param);

            MockHttpServletRequest request = prepareRequest("/pd/local/docs/a.txt");

            ErrorPageBizException exception = assertThrows(ErrorPageBizException.class,
                    () -> controller.downAttachment("local", null, null, request));

            assertEquals(ErrorCode.BIZ_UNSUPPORTED_PROXY_DOWNLOAD.getCode(), exception.getCode());
            assertEquals(0, fileService.downloadCallCount);
        }

        @Test
        @DisplayName("微软系配置代理域名时应拒绝服务端代理下载入口")
        void downAttachment_microsoftProxyDomainConfigured_throwUnsupported() throws Exception {
            StubMicrosoftDriveService fileService = new StubMicrosoftDriveService();
            MicrosoftDriveParam param = new MicrosoftDriveParam();
            ReflectionTestUtils.setField(param, "enableProxyDownload", true);
            ReflectionTestUtils.setField(param, "proxyDomain", "https://proxy.example.com");
            registerService("onedrive", fileService, param);

            MockHttpServletRequest request = prepareRequest("/pd/onedrive/docs/a.txt");

            ErrorPageBizException exception = assertThrows(ErrorPageBizException.class,
                    () -> controller.downAttachment("onedrive", null, null, request));

            assertEquals(ErrorCode.BIZ_UNSUPPORTED_PROXY_DOWNLOAD.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("WebDAV 重定向模式时应拒绝服务端代理下载入口")
        void downAttachment_webdavRedirectMode_throwUnsupported() throws Exception {
            WebdavServiceImpl fileService = new WebdavServiceImpl();
            WebdavParam param = new WebdavParam();
            ReflectionTestUtils.setField(param, "redirectMode", true);
            registerService("webdav", fileService, param);

            MockHttpServletRequest request = prepareRequest("/pd/webdav/docs/a.txt");

            ErrorPageBizException exception = assertThrows(ErrorPageBizException.class,
                    () -> controller.downAttachment("webdav", null, null, request));

            assertEquals(ErrorCode.BIZ_UNSUPPORTED_PROXY_DOWNLOAD.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("签名必需但缺失时应拒绝访问")
        void downAttachment_signatureRequiredButMissing_throwInvalidSignature() {
            StubProxyTransferService fileService = new StubProxyTransferService();
            fileService.signatureRequired = true;
            registerService("local", fileService, new ProxyTransferParam());

            MockHttpServletRequest request = prepareRequest("/pd/local/docs/a.txt");

            ErrorPageBizException exception = assertThrows(ErrorPageBizException.class,
                    () -> controller.downAttachment("local", null, null, request));

            assertEquals(ErrorCode.BIZ_INVALID_SIGNATURE.getCode(), exception.getCode());
            assertEquals(0, fileService.downloadCallCount);
        }

        @Test
        @DisplayName("签名路径不匹配时应拒绝访问")
        void downAttachment_signaturePathMismatch_throwInvalidSignature() {
            StubProxyTransferService fileService = new StubProxyTransferService();
            registerService("local", fileService, new ProxyTransferParam());

            String signature = ProxyDownloadUrlUtils.generatorPermanentSignature(1, "docs/a.txt", 0, null);
            MockHttpServletRequest request = prepareRequest("/pd/local/docs/b.txt");

            ErrorPageBizException exception = assertThrows(ErrorPageBizException.class,
                    () -> controller.downAttachment("local", signature, null, request));

            assertEquals(ErrorCode.BIZ_INVALID_SIGNATURE.getCode(), exception.getCode());
            assertEquals(0, fileService.downloadCallCount);
        }

        @Test
        @DisplayName("有效签名应透传限速快照到下载实现")
        void downAttachment_validSignature_shouldPassLimitSnapshot() throws Exception {
            StubProxyTransferService fileService = new StubProxyTransferService();
            fileService.signatureRequired = true;
            registerService("local", fileService, new ProxyTransferParam());

            String signature = ProxyDownloadUrlUtils.generatorSignature(1, "docs/a.txt", 1800, 10, true, null);
            MockHttpServletRequest request = prepareRequest("/pd/local/docs/a.txt");

            ResponseEntity<Resource> responseEntity = controller.downAttachment("local", signature, null, request);

            assertSame(fileService.responseEntity, responseEntity);
            assertEquals(1, fileService.downloadCallCount);
            assertEquals(10, fileService.lastEffectiveProxyLimitSpeed);
        }

        @ParameterizedTest
        @CsvSource({"1024, 5120", "1024, 512", "1024, 0", "0, 5120"})
        @DisplayName("签名中的用户限速应覆盖存储源默认值")
        void downAttachment_signedUserLimit_shouldOverrideStorageLimit(int storageLimit, int userLimit) throws Exception {
            StubProxyTransferService fileService = new StubProxyTransferService();
            ProxyTransferParam param = new ProxyTransferParam();
            ReflectionTestUtils.setField(param, "proxyLimitSpeed", storageLimit);
            registerService("local", fileService, param);

            String signature = ProxyDownloadUrlUtils.generatorSignature(1, "docs/a.txt", 1800, userLimit, true, null);
            MockHttpServletRequest request = prepareRequest("/pd/local/docs/a.txt");

            ResponseEntity<Resource> responseEntity = controller.downAttachment("local", signature, null, request);

            assertSame(fileService.responseEntity, responseEntity);
            assertEquals(userLimit, fileService.lastEffectiveProxyLimitSpeed);
        }

        @Test
        @DisplayName("新版规则启用后应拒绝未绑定用户的旧签名")
        void downAttachment_accessRuleActiveLegacySignature_throwInvalidSignature() {
            StubProxyTransferService fileService = new StubProxyTransferService();
            registerService("local", fileService, new ProxyTransferParam());
            fileAccessRules.enforced = true;

            String signature = ProxyDownloadUrlUtils.generatorPermanentSignature(1, "docs/a.txt", 0, null);
            MockHttpServletRequest request = prepareRequest("/pd/local/docs/a.txt");

            ErrorPageBizException exception = assertThrows(ErrorPageBizException.class,
                    () -> controller.downAttachment("local", signature, null, request));

            assertEquals(ErrorCode.BIZ_INVALID_SIGNATURE.getCode(), exception.getCode());
            assertEquals(0, fileService.downloadCallCount);
        }

        @Test
        @DisplayName("新版规则启用后应按签名用户校验查看规则")
        void downAttachment_accessRuleActiveUserSignature_shouldCheckRuleUser() throws Exception {
            StubProxyTransferService fileService = new StubProxyTransferService();
            registerService("local", fileService, new ProxyTransferParam());
            fileAccessRules.enforced = true;

            String signature = ProxyDownloadUrlUtils.generatorPermanentSignature(1, "docs/a.txt", 0, 7);
            MockHttpServletRequest request = prepareRequest("/pd/local/docs/a.txt");

            ResponseEntity<Resource> responseEntity = controller.downAttachment("local", signature, null, request);

            assertSame(fileService.responseEntity, responseEntity);
            assertEquals(7, fileAccessRules.userId);
            assertEquals("docs/a.txt", fileAccessRules.path);
        }

        @Test
        @DisplayName("新版规则拒绝签名用户时应停止代理下载")
        void downAttachment_accessRuleDenied_throwInvalidSignature() {
            StubProxyTransferService fileService = new StubProxyTransferService();
            registerService("local", fileService, new ProxyTransferParam());
            fileAccessRules.enforced = true;
            fileAccessRules.allowed = false;

            String signature = ProxyDownloadUrlUtils.generatorPermanentSignature(1, "docs/a.txt", 0, 7);
            MockHttpServletRequest request = prepareRequest("/pd/local/docs/a.txt");

            ErrorPageBizException exception = assertThrows(ErrorPageBizException.class,
                    () -> controller.downAttachment("local", signature, null, request));

            assertEquals(ErrorCode.BIZ_INVALID_SIGNATURE.getCode(), exception.getCode());
            assertEquals(0, fileService.downloadCallCount);
        }

    }

    @Nested
    @DisplayName("路径安全")
    class PathSecurityTest {

        @ParameterizedTest
        @ValueSource(strings = {"../secret.txt", "%2e%2e/secret.txt", "%252e%252e/secret.txt"})
        @DisplayName("即使历史签名有效也在查找存储源前拒绝目录穿越")
        void downAttachment_validSignatureWithTraversal_rejects(String path) {
            String signature = ProxyDownloadUrlUtils.generatorPermanentSignature(1, path, 0, null);
            assertNotNull(ProxyDownloadUrlUtils.parseAndValidate(1, path, signature));
            MockHttpServletRequest request = prepareRequest("/pd/ftpfixture/" + path);

            assertThrows(FilePathSecurityBizException.class,
                    () -> controller.downAttachment("ftpfixture", signature, null, request));
        }

        @ParameterizedTest
        @ValueSource(strings = {"..", "%2e%2e", "%252e%252e"})
        @DisplayName("隐藏文件参数不能引入目录跳转")
        void downAttachment_filenameTraversal_rejects(String filename) {
            String signature = ProxyDownloadUrlUtils.generatorPermanentSignature(1, "docs/" + filename, 0, null);
            MockHttpServletRequest request = prepareRequest("/pd/ftpfixture/docs");

            assertThrows(FilePathSecurityBizException.class,
                    () -> controller.downAttachment("ftpfixture", signature, filename, request));
        }

    }

    private MockHttpServletRequest prepareRequest(String pathWithinHandlerMapping) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", pathWithinHandlerMapping);
        request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/pd/{storageKey}/**");
        request.setAttribute(HandlerMapping.PATH_WITHIN_HANDLER_MAPPING_ATTRIBUTE, pathWithinHandlerMapping);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request, new MockHttpServletResponse()));
        return request;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void registerService(String storageKey, AbstractBaseFileService fileService, IStorageParam param) {
        fileService.init(storageKey, 1, param);
        storageSourceResolver.register(storageKey, fileService);
    }

    private static SystemConfigService systemConfigService() {
        SystemConfigDTO systemConfig = new SystemConfigDTO();
        systemConfig.setRecordProxyDownloadLog(false);
        SystemConfigService systemConfigService = mock(SystemConfigService.class);
        when(systemConfigService.getSystemConfig()).thenReturn(systemConfig);
        return systemConfigService;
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

    private static class StubFileAccessRules implements FileAccessRules {

        private boolean enforced;

        private boolean allowed = true;

        private Integer userId;

        private String path;

        @Override
        public boolean isEnforced() {
            return enforced;
        }

        @Override
        public boolean isViewAllowed(Integer userId, Integer storageId, String path, FileTypeEnum fileType) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean isDownloadAllowed(Integer userId, Integer storageId, String path) {
            this.userId = userId;
            this.path = path;
            return allowed;
        }

        @Override
        public void requireOperationAllowed(Integer userId, Integer storageId, String path, FileTypeEnum fileType) {
            throw new UnsupportedOperationException();
        }

    }

    private abstract static class StubProxyTransferServiceBase<P extends ProxyTransferParam>
            extends AbstractProxyTransferService<P> {

        final ResponseEntity<Resource> responseEntity = ResponseEntity.ok(new ByteArrayResource(new byte[0]));

        int downloadCallCount;

        String lastDownloadPath;

        Integer lastEffectiveProxyLimitSpeed;

        boolean signatureRequired;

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
        public void uploadFile(String pathAndName, InputStream inputStream, Long size) {
        }

        @Override
        public ResponseEntity<Resource> downloadToStream(String pathAndName) {
            downloadCallCount++;
            lastDownloadPath = pathAndName;
            lastEffectiveProxyLimitSpeed = getEffectiveProxyLimitSpeed();
            return responseEntity;
        }

        @Override
        public boolean isProxyDownloadSignatureRequired() {
            return signatureRequired;
        }

        @Override
        public StorageTypeEnum getStorageTypeEnum() {
            return StorageTypeEnum.LOCAL;
        }

    }

    private static class StubProxyTransferService extends StubProxyTransferServiceBase<ProxyTransferParam> {
    }

    private static class StubOptionalProxyTransferService extends StubProxyTransferServiceBase<OptionalProxyTransferParam> {
    }

    private static class StubMicrosoftDriveService extends AbstractMicrosoftDriveService<MicrosoftDriveParam> {

        @Override
        public void init() {
        }

        @Override
        public String getType() {
            return "me";
        }

        @Override
        protected MicrosoftCloudEnum getCloud() {
            return MicrosoftCloudEnum.GLOBAL;
        }

        @Override
        public StorageTypeEnum getStorageTypeEnum() {
            return StorageTypeEnum.ONE_DRIVE;
        }

    }

}