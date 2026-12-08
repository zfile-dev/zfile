package im.zhaojun.zfile.module.share.controller;

import im.zhaojun.zfile.module.share.service.ShareDownloadSignService;
import im.zhaojun.zfile.module.storage.service.StoragePermissionService;
import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.testutil.ZFileAuthUtilTestSupport;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.onlyoffice.context.OnlyOfficeCallbackContext;
import im.zhaojun.zfile.module.onlyoffice.service.OnlyOfficeConfigService;
import im.zhaojun.zfile.module.onlyoffice.service.OnlyOfficePreviewAvailabilityService;
import im.zhaojun.zfile.module.share.model.dto.ShareEntryDTO;
import im.zhaojun.zfile.module.share.model.entity.ShareLink;
import im.zhaojun.zfile.module.share.model.enums.ShareEntryTypeEnum;
import im.zhaojun.zfile.module.share.model.enums.ShareTypeEnum;
import im.zhaojun.zfile.module.share.model.request.CreateShareLinkRequest;
import im.zhaojun.zfile.module.share.model.request.ShareFileListRequest;
import im.zhaojun.zfile.module.share.model.request.ShareFilePreviewRequest;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.share.model.request.ShareLinkListRequest;
import im.zhaojun.zfile.module.share.model.request.ShareOnlyOfficeConfigTokenRequest;
import im.zhaojun.zfile.module.share.model.result.CreateShareLinkResult;
import im.zhaojun.zfile.module.share.model.result.ShareFileInfoResult;
import im.zhaojun.zfile.module.share.model.result.ShareLinkResult;
import im.zhaojun.zfile.module.share.service.ShareLinkFileService;
import im.zhaojun.zfile.module.share.service.ShareLinkService;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.service.UserQueryService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Document;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.exception.ErrorCode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link ShareLinkController} 控制器测试。
 *
 * @author zhaojun
 */
@DisplayName("ShareLinkController 控制器测试")
class ShareLinkControllerTest {

    private final StubShareLinkService shareLinkService = new StubShareLinkService();

    private final StubShareLinkFileService shareLinkFileService = new StubShareLinkFileService();

    private final StubSystemConfigService systemConfigService = new StubSystemConfigService();

    private final OnlyOfficeConfigService onlyOfficeConfigService = new OnlyOfficeConfigService();

    private final OnlyOfficePreviewAvailabilityService onlyOfficePreviewAvailabilityService = org.mockito.Mockito.mock(OnlyOfficePreviewAvailabilityService.class);

    private final StubUserQueryService userService = new StubUserQueryService();

    private final StubAuditLogService auditLogService = new StubAuditLogService();

    private final ShareDownloadSignService shareDownloadSignService = org.mockito.Mockito.mock(ShareDownloadSignService.class);

    private final ShareLinkController controller = new ShareLinkController();

    private final Object previousUserQueryService = ZFileAuthUtilTestSupport.install(userService);

    ShareLinkControllerTest() {
        setField(controller, "storagePermissionService", org.mockito.Mockito.mock(StoragePermissionService.class));
        setField(controller, "shareDownloadSignService", shareDownloadSignService);
        setField(controller, "shareLinkService", shareLinkService);
        setField(controller, "shareLinkFileService", shareLinkFileService);
        setField(controller, "systemConfigService", systemConfigService);
        setField(controller, "onlyOfficeConfigService", onlyOfficeConfigService);
        setField(controller, "onlyOfficePreviewAvailabilityService", onlyOfficePreviewAvailabilityService);
        setField(controller, "auditLogService", auditLogService);
        setField(onlyOfficeConfigService, "systemConfigService", systemConfigService);
    }

    @AfterEach
    void tearDown() {
        ZFileAuthUtilTestSupport.restore(previousUserQueryService);
        OnlyOfficeCallbackContext.clear();
        auditLogService.reset();
    }

    @Test
    @DisplayName("资源预览校验密码后签发分享地址，不暴露原始存储地址")
    void getShareFilePreviewUrl_shouldIssueScopedUrl() {
        systemConfigService.backendDomain = "https://file.jun6.net";
        shareLinkFileService.shareLink = new ShareLink();
        FileItemResult item = new FileItemResult();
        item.setType(FileTypeEnum.FILE);
        item.setUrl("https://origin.example.com/private/image.png");
        shareLinkFileService.fileItemResult = item;
        ShareFilePreviewRequest request = new ShareFilePreviewRequest();
        request.setShareKey("share123");
        request.setPath("/docs/图片.png");
        request.setSharePassword("share-password");
        request.setFolderPassword("folder-password");
        org.mockito.Mockito.when(shareDownloadSignService.generate("share123", "/docs/图片.png")).thenReturn("resource-sign");

        String url = controller.getShareFilePreviewUrl(request).getData();

        assertEquals("https://file.jun6.net/api/share/download/share123?path=/docs/%E5%9B%BE%E7%89%87.png&sign=resource-sign", url);
        assertEquals("share123", shareLinkFileService.lastShareKey);
        assertEquals("share-password", shareLinkFileService.lastSharePassword);
        assertEquals("/docs/图片.png", shareLinkFileService.lastPath);
        assertEquals("folder-password", shareLinkFileService.lastFolderPassword);
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "folder", "forbidden"})
    @DisplayName("不存在、目录或无内容权限的资源不签发地址")
    void getShareFilePreviewUrl_shouldRejectUnavailableResource(String kind) {
        if (!kind.equals("missing")) {
            FileItemResult item = new FileItemResult();
            item.setType(kind.equals("folder") ? FileTypeEnum.FOLDER : FileTypeEnum.FILE);
            shareLinkFileService.fileItemResult = item;
        }
        ShareFilePreviewRequest request = new ShareFilePreviewRequest();
        request.setShareKey("share123");
        request.setPath("/resource");

        BizException error = assertThrows(BizException.class, () -> controller.getShareFilePreviewUrl(request));

        assertEquals((kind.equals("forbidden") ? ErrorCode.BIZ_SHARE_CONTENT_FORBIDDEN : ErrorCode.BIZ_FILE_NOT_EXIST).getCode(), error.getCode());
        org.mockito.Mockito.verifyNoInteractions(shareDownloadSignService);
    }

    @Nested
    @DisplayName("基础分享接口")
    class BasicShareApiTest {

        @Test
        @DisplayName("创建分享应返回服务层生成结果")
        void createShareLink_success_returnServiceResult() {
            CreateShareLinkResult serviceResult = new CreateShareLinkResult();
            serviceResult.setShareKey("share123");
            shareLinkService.createResult = serviceResult;
            CreateShareLinkRequest request = new CreateShareLinkRequest();
            request.setStorageKey("local");
            request.setSharePath("/docs");
            request.setShareType(ShareTypeEnum.FILE);
            request.setShareEntries(List.of(new ShareEntryDTO("report.pdf", ShareEntryTypeEnum.FILE)));
            request.setPassword("secret");

            AjaxJson<CreateShareLinkResult> result = controller.createShareLink(request);

            assertEquals(AjaxJson.CODE_SUCCESS, result.getCode());
            assertSame(serviceResult, result.getData());
            assertSame(request, shareLinkService.lastCreateRequest);
            assertEquals(AuditLogActionEnum.SHARE_CREATE, auditLogService.lastCall.action);
            assertTrue(auditLogService.lastCall.success);
            assertEquals("SHARE", auditLogService.lastCall.resourceType);
            assertEquals("share123", auditLogService.lastCall.resourceId);
            assertEquals("local", auditLogService.lastDetail().get("storageKey"));
            assertEquals(ShareTypeEnum.FILE, auditLogService.lastDetail().get("shareType"));
            assertEquals(1, auditLogService.lastDetail().get("entryCount"));
            assertEquals("share123", auditLogService.lastDetail().get("shareKey"));
            assertFalse(auditLogService.lastDetail().containsKey("password"));
            assertFalse(auditLogService.lastDetail().containsValue("secret"));
        }

        @Test
        @DisplayName("获取分享文件列表应先补齐默认值再委托")
        void getShareFileList_shouldApplyDefaultsBeforeDelegate() {
            ShareFileInfoResult serviceResult = new ShareFileInfoResult();
            shareLinkFileService.shareFileInfoResult = serviceResult;
            ShareFileListRequest request = new ShareFileListRequest();
            request.setShareKey("share123");
            request.setPassword("sharePwd");

            AjaxJson<ShareFileInfoResult> result = controller.getShareFileList(request);

            assertSame(serviceResult, result.getData());
            assertEquals("share123", shareLinkFileService.lastShareKey);
            assertEquals("/", shareLinkFileService.lastListPath);
            assertEquals("sharePwd", shareLinkFileService.lastListPassword);
            assertEquals("name", shareLinkFileService.lastOrderBy);
            assertEquals("asc", shareLinkFileService.lastOrderDirection);
        }

        @Test
        @DisplayName("清理过期分享应使用当前用户 ID")
        void deleteExpiredShares_shouldUseCurrentUserId() {
            OnlyOfficeCallbackContext.set(200, "/");
            shareLinkService.deletedExpiredCount = 3;

            AjaxJson<Integer> result = controller.deleteExpiredShares();

            assertEquals(3, result.getData());
            assertEquals(200, shareLinkService.lastDeleteExpiredUserId);
        }

        @Test
        @DisplayName("清空我的全部分享应使用当前用户 ID 并返回删除数量")
        void deleteAllMyShares_shouldUseCurrentUserId() {
            OnlyOfficeCallbackContext.set(200, "/");
            shareLinkService.deletedAllCount = 5;

            AjaxJson<Integer> result = controller.deleteAllMyShares();

            assertEquals(5, result.getData());
            assertEquals(200, shareLinkService.lastDeleteAllUserId);
        }

    }

    @Nested
    @DisplayName("getShareOnlyOfficeConfigToken")
    class GetShareOnlyOfficeConfigTokenTest {

        @Test
        @DisplayName("分享预览应校验分享和目录密码后生成只读配置")
        void getShareOnlyOfficeConfigToken_success_returnReadonlyPayload() {
            systemConfigService.backendDomain = "https://file.jun6.net";
            // 开启历史功能，验证分享页仍不能查看历史。
            systemConfigService.onlyOfficeSecret = "secret";

            ShareLink shareLink = new ShareLink();
            shareLink.setShareKey("share123");
            shareLink.setStorageKey("a");
            shareLink.setSharePath("/root/文档");
            shareLink.setUserId(200);
            shareLinkFileService.shareLink = shareLink;

            FileItemResult fileItemResult = new FileItemResult();
            fileItemResult.setName("电子+表格 &预算.xlsx");
            fileItemResult.setUrl("https://origin.example.com/file.xlsx");
            shareLinkFileService.fileItemResult = fileItemResult;

            User user = new User();
            user.setId(200);
            user.setUsername("owner");
            user.setNickname("分享者");
            userService.user = user;

            ShareOnlyOfficeConfigTokenRequest request = new ShareOnlyOfficeConfigTokenRequest();
            request.setShareKey("share123");
            request.setPath("/电子+表格 &预算.xlsx");
            request.setSharePassword("share+Pwd&");
            request.setFolderPassword("folderPwd");

            org.mockito.Mockito.when(shareDownloadSignService.generate("share123", "/电子+表格 &预算.xlsx"))
                    .thenReturn("signed-download-token");
            AjaxJson<ObjectNode> result = controller.getShareOnlyOfficeConfigToken(request);

            assertEquals(AjaxJson.CODE_SUCCESS, result.getCode());
            org.mockito.Mockito.verify(onlyOfficePreviewAvailabilityService).verify();
            assertNotNull(result.getData());
            assertEquals("share123", shareLinkFileService.lastShareKey);
            assertEquals("share+Pwd&", shareLinkFileService.lastSharePassword);
            assertEquals("/电子+表格 &预算.xlsx", shareLinkFileService.lastPath);
            assertEquals("folderPwd", shareLinkFileService.lastFolderPassword);
            assertEquals("电子+表格 &预算.xlsx", result.getData().at("/document/title").asText());
            String documentUrl = result.getData().at("/document/url").asText();
            assertTrue(documentUrl.startsWith("https://file.jun6.net/api/share/download/share123?"));
            assertTrue(documentUrl.contains("%2B"));
            assertTrue(documentUrl.contains("%26"));
            String decodedUrl = URLDecoder.decode(documentUrl, StandardCharsets.UTF_8);
            assertTrue(decodedUrl.contains("path=/电子+表格 &预算.xlsx"));
            assertTrue(decodedUrl.contains("sign=signed-download-token"));
            assertFalse(decodedUrl.contains("password="));
            assertFalse(decodedUrl.contains("share+Pwd&"));
            org.mockito.Mockito.verify(shareDownloadSignService).generate("share123", "/电子+表格 &预算.xlsx");
            assertFalse(result.getData().at("/document/permissions/edit").asBoolean());
            assertTrue(result.getData().at("/document/permissions/download").asBoolean());
            assertTrue(result.getData().at("/document/permissions/print").asBoolean());
            assertFalse(result.getData().at("/document/permissions/history").asBoolean());
        }

    }

    @Nested
    @DisplayName("exportUserShares")
    class ExportUserSharesTest {

        @Test
        @DisplayName("用户导出应写入 Excel 且不包含分享密码列")
        void exportUserShares_shouldWriteWorkbookWithoutPasswordColumn() throws Exception {
            systemConfigService.backendDomain = "https://zfile.example/";

            ShareLinkResult item = new ShareLinkResult();
            item.setShareKey("share 1/二");
            item.setStorageName("本地存储");
            item.setSharePath("/docs");
            item.setShareEntries(List.of(new ShareEntryDTO("report.pdf", ShareEntryTypeEnum.FILE)));
            item.setShareType(ShareTypeEnum.FILE);
            item.setNeedPassword(true);
            item.setPassword(null);
            item.setIgnoreFolderPassword(false);
            item.setCreateDate(new Date());
            item.setAccessCount(2);
            item.setDownloadCount(1);
            item.setExpired(false);
            shareLinkService.userExportList = List.of(item);

            ShareLinkListRequest request = new ShareLinkListRequest();
            MockHttpServletResponse response = new MockHttpServletResponse();

            controller.exportUserShares(request, response);

            assertSame(request, shareLinkService.lastExportRequest);
            assertEquals(MediaType.APPLICATION_OCTET_STREAM_VALUE, response.getContentType());
            assertTrue(response.getContentAsByteArray().length > 0);
            String workbookXml = readZipText(response.getContentAsByteArray());
            assertTrue(workbookXml.contains("分享链接"));
            assertTrue(workbookXml.contains("https://zfile.example/share/share%201%2F%E4%BA%8C"));
            assertTrue(workbookXml.contains("忽略文件夹密码"));
            // 用户导出禁止包含分享密码列与「创建用户」列
            assertFalse(workbookXml.contains("分享密码"));
            assertFalse(workbookXml.contains("创建用户"));
        }

    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("分享附件请求透传到本站代理并拒绝外部目标")
    void downloadShareFile_attachmentRequest_requiresLocalProxy(boolean local) {
        systemConfigService.backendDomain = "https://file.jun6.net";
        shareLinkFileService.downloadUrl = local ? "/pd/local/report.xlsx?signature=abc" : "https://external.example/report.xlsx";
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("download", "true");
        MockHttpServletResponse response = new MockHttpServletResponse();
        if (local) {
            controller.downloadShareFile("share123", "/report.xlsx", "sign", request, response);
            assertEquals("/pd/local/report.xlsx?signature=abc", response.getForwardedUrl());
            assertEquals(Boolean.TRUE, request.getAttribute(im.zhaojun.zfile.core.util.RequestHolder.DOWNLOAD_ATTACHMENT_ATTRIBUTE));
        } else {
            BizException error = assertThrows(BizException.class,
                    () -> controller.downloadShareFile("share123", "/report.xlsx", "sign", request, response));
            assertEquals(ErrorCode.BIZ_UNSUPPORTED_PROXY_DOWNLOAD.getCode(), error.getCode());
        }
        assertTrue(shareLinkFileService.lastDownloadAttachment);
    }

    private String readZipText(byte[] content) throws IOException {
        Path tempFile = Files.createTempFile("user-share-export-", ".xlsx");
        Files.write(tempFile, content);
        StringBuilder builder = new StringBuilder();
        DocumentBuilderFactory documentBuilderFactory = DocumentBuilderFactory.newInstance();
        try {
            documentBuilderFactory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            documentBuilderFactory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
        try (ZipFile zipFile = new ZipFile(tempFile.toFile())) {
            zipFile.stream()
                    .filter(entry -> !entry.isDirectory() && entry.getName().endsWith(".xml"))
                    .forEach(entry -> {
                        try (InputStream inputStream = zipFile.getInputStream(entry)) {
                            Document document = documentBuilderFactory.newDocumentBuilder().parse(inputStream);
                            builder.append(document.getDocumentElement().getTextContent());
                        } catch (Exception e) {
                            throw new AssertionError(e);
                        }
                    });
        } finally {
            Files.deleteIfExists(tempFile);
        }
        return builder.toString();
    }

    @Nested
    @DisplayName("downloadShareFile")
    class DownloadShareFileTest {

        @Test
        @DisplayName("外部下载地址应返回 302 并禁止缓存")
        void downloadShareFile_externalUrl_returnRedirectResponse() {
            systemConfigService.backendDomain = "https://file.jun6.net";
            shareLinkFileService.downloadUrl = "https://download.example.com/file.zip";

            ResponseEntity<?> result = controller.downloadShareFile("share123",
                    "/file.zip",
                    "sign",
                    new MockHttpServletRequest(),
                    new MockHttpServletResponse());

            assertEquals(302, result.getStatusCode().value());
            assertEquals("https://download.example.com/file.zip", result.getHeaders().getFirst(HttpHeaders.LOCATION));
            assertEquals("no-cache, no-store, must-revalidate, private",
                    result.getHeaders().getFirst(HttpHeaders.CACHE_CONTROL));
            assertEquals("share123", shareLinkFileService.lastDownloadShareKey);
            assertEquals("/file.zip", shareLinkFileService.lastDownloadPath);
            assertEquals("sign", shareLinkFileService.lastDownloadPassword);
        }

        @Test
        @DisplayName("系统异常保留自身错误码原样抛出")
        void downloadShareFile_systemException_shouldPropagate() {
            SystemException failure = new SystemException(ErrorCode.SYSTEM_FOLDER_READ_FAILED);
            shareLinkFileService.downloadFailure = failure;

            SystemException exception = assertThrows(SystemException.class,
                    () -> controller.downloadShareFile("share123", "/file.zip", "sign",
                            new MockHttpServletRequest(), new MockHttpServletResponse()));

            assertSame(failure, exception);
        }

    }

    private void setField(Object target, String fieldName, Object value) {
        try {
            Class<?> current = target.getClass();
            while (current != null) {
                try {
                    Field field = current.getDeclaredField(fieldName);
                    field.setAccessible(true);
                    field.set(target, value);
                    return;
                } catch (NoSuchFieldException ignored) {
                    current = current.getSuperclass();
                }
            }
            throw new NoSuchFieldException(fieldName);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("设置测试字段失败: " + fieldName, e);
        }
    }


    private static class StubShareLinkService extends ShareLinkService {

        private CreateShareLinkResult createResult;

        private CreateShareLinkRequest lastCreateRequest;

        private List<ShareLinkResult> userExportList = List.of();

        private ShareLinkListRequest lastExportRequest;

        private Integer lastDeleteExpiredUserId;

        private int deletedExpiredCount;

        private Integer lastDeleteAllUserId;

        private int deletedAllCount;

        @Override
        public CreateShareLinkResult createShareLink(CreateShareLinkRequest request) {
            this.lastCreateRequest = request;
            return createResult;
        }

        @Override
        public List<ShareLinkResult> getUserShareExportList(ShareLinkListRequest request) {
            this.lastExportRequest = request;
            return userExportList;
        }

        @Override
        public int deleteExpiredLinksByUserId(Integer userId) {
            this.lastDeleteExpiredUserId = userId;
            return deletedExpiredCount;
        }

        @Override
        public int deleteAllLinksByUserId(Integer userId) {
            this.lastDeleteAllUserId = userId;
            return deletedAllCount;
        }

    }

    private static class StubAuditLogService extends AuditLogService {

        private AuditCall lastCall;

        @Override
        public void success(AuditLogActionEnum action, String resourceType, Object resourceId,
                            String resourceName, String summary, Object detail) {
            lastCall = new AuditCall(action, true, resourceType, resourceId, resourceName, summary, detail);
        }

        @Override
        public void fail(AuditLogActionEnum action, String resourceType, Object resourceId,
                         String resourceName, String summary, Object detail) {
            lastCall = new AuditCall(action, false, resourceType, resourceId, resourceName, summary, detail);
        }

        @SuppressWarnings("unchecked")
        private Map<String, Object> lastDetail() {
            return (Map<String, Object>) lastCall.detail;
        }

        private void reset() {
            lastCall = null;
        }

    }

    private static class AuditCall {

        private final AuditLogActionEnum action;

        private final boolean success;

        private final String resourceType;

        private final Object resourceId;

        private final String resourceName;

        private final String summary;

        private final Object detail;

        private AuditCall(AuditLogActionEnum action, boolean success, String resourceType, Object resourceId,
                          String resourceName, String summary, Object detail) {
            this.action = action;
            this.success = success;
            this.resourceType = resourceType;
            this.resourceId = resourceId;
            this.resourceName = resourceName;
            this.summary = summary;
            this.detail = detail;
        }

    }

    private static class StubShareLinkFileService extends ShareLinkFileService {

        private boolean lastDownloadAttachment;

        private ShareLink shareLink;

        private FileItemResult fileItemResult;

        private ShareFileInfoResult shareFileInfoResult;

        private String downloadUrl;

        private RuntimeException downloadFailure;

        private String lastShareKey;

        private String lastSharePassword;

        private String lastPath;

        private String lastFolderPassword;

        private String lastListPath;

        private String lastListPassword;

        private String lastOrderBy;

        private String lastOrderDirection;

        private String lastDownloadShareKey;

        private String lastDownloadPath;

        private String lastDownloadPassword;

        private String lastDownloadFolderPassword;

        @Override
        public ShareFileInfoResult getShareFileList(String shareKey,
                                                    String path,
                                                    String password,
                                                    String folderPassword,
                                                    String orderBy,
                                                    String orderDirection) {
            this.lastShareKey = shareKey;
            this.lastListPath = path;
            this.lastListPassword = password;
            this.lastFolderPassword = folderPassword;
            this.lastOrderBy = orderBy;
            this.lastOrderDirection = orderDirection;
            return shareFileInfoResult;
        }

        @Override
        public ShareLink getPreviewableShareLink(String shareKey, String password) {
            this.lastShareKey = shareKey;
            this.lastSharePassword = password;
            return shareLink;
        }

        @Override
        public FileItemResult getShareFileItem(ShareLink shareLink, String filePath, String folderPassword) {
            this.lastPath = filePath;
            this.lastFolderPassword = folderPassword;
            return fileItemResult;
        }

        @Override
        public String getShareFileDownloadUrl(String shareKey, String path, String sign, boolean download) {
            this.lastDownloadAttachment = download;
            this.lastDownloadShareKey = shareKey;
            this.lastDownloadPath = path;
            this.lastDownloadPassword = sign;
            if (downloadFailure != null) {
                throw downloadFailure;
            }
            return downloadUrl;
        }

    }

    private static class StubSystemConfigService extends SystemConfigService {

        private final SystemConfigDTO systemConfigDTO = new SystemConfigDTO();

        private String backendDomain = "https://example.com";

        private String onlyOfficeSecret;

        @Override
        public SystemConfigDTO getSystemConfig() {
            systemConfigDTO.setOnlyOfficeSecret(onlyOfficeSecret);
            return systemConfigDTO;
        }

        @Override
        public String getAxiosFromDomainOrSetting() {
            return backendDomain;
        }

    }

    private static class StubUserQueryService extends UserQueryService {

        private User user;

        @Override
        public User getById(Integer id) {
            return user;
        }

    }

}