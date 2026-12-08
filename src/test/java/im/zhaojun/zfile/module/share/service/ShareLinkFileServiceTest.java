package im.zhaojun.zfile.module.share.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.exception.biz.StorageSourceFileForbiddenAccessBizException;
import im.zhaojun.zfile.module.log.model.enums.AuditLogSceneEnum;
import im.zhaojun.zfile.module.share.context.ShareAccessContext;
import im.zhaojun.zfile.module.share.model.entity.ShareLink;
import im.zhaojun.zfile.module.share.model.result.ShareFileInfoResult;
import im.zhaojun.zfile.module.share.model.result.ShareLinkResult;
import im.zhaojun.zfile.module.storage.extension.FileAccessRules;
import im.zhaojun.zfile.module.storage.extension.ThumbnailUrlIssuer;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.query.FileQueryAppService;
import im.zhaojun.zfile.module.storage.service.query.StorageSourceResolver;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseItemAppRequest;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseItemCoreResult;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseListAppRequest;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseListCoreResult;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseSceneTypeEnum;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Spy;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link ShareLinkFileService} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ShareLinkFileService 单元测试")
class ShareLinkFileServiceTest {

    @Mock
    private ShareLinkService shareLinkService;

    @Mock
    private im.zhaojun.zfile.module.config.service.SystemConfigService systemConfigService;

    @Mock
    private FileQueryAppService fileQueryAppService;

    @Mock
    private StorageSourceResolver storageSourceResolver;

    @Mock
    private ShareDownloadSignService shareDownloadSignService;

    @Mock
    private FileAccessRules fileAccessRules;

    @Mock
    private ThumbnailUrlIssuer thumbnailUrlIssuer;

    @Mock
    private AbstractBaseFileService<?> fileService;

    @Spy
    private ShareEntryScopeValidator shareEntryScopeValidator = new ShareEntryScopeValidator();

    @InjectMocks
    private ShareLinkFileService service;

    private void acceptSign(String path) {
        when(shareDownloadSignService.validate("share-1", path, "sign")).thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        ShareAccessContext.clear();
    }

    @Test
    @DisplayName("仅允许预览的分享拒绝显式附件下载")
    void getShareFileDownloadUrl_attachmentWithoutPermission_rejects() {
        acceptSign("/a.txt");
        ShareLink share = createShareLink(null);
        share.setAllowPreview(true);
        share.setAllowDownload(false);
        when(shareLinkService.getValidShareLink("share-1")).thenReturn(share);

        BizException error = assertThrows(BizException.class,
                () -> service.getShareFileDownloadUrl("share-1", "/a.txt", "sign", true));

        assertEquals(ErrorCode.BIZ_SHARE_CONTENT_FORBIDDEN.getCode(), error.getCode());
        verifyNoInteractions(storageSourceResolver);
        verify(shareLinkService, never()).incrementDownloadCount("share-1");
    }

    @ParameterizedTest
    @CsvSource({"true,true", "true,false", "false,true"})
    @DisplayName("分享附件地址由实际文件响应归属和下载权限共同决定")
    void getShareFileList_attachmentUrl_usesShareSignature(boolean downloadAllowed, boolean local) throws Exception {
        ShareLink share = createShareLink(null);
        share.setAllowDownload(downloadAllowed);
        FileItemResult item = createFileItem("a.txt");
        item.setUrl(local ? "https://zfile.example/pd/local/a.txt?signature=origin" : "https://external.example/a.txt");
        item.setDownloadUrl("/obsolete?download=true");
        when(shareLinkService.getVisitableShareLink("share-1")).thenReturn(share);
        when(fileQueryAppService.list(org.mockito.ArgumentMatchers.any(BrowseListAppRequest.class)))
                .thenReturn(BrowseListCoreResult.builder().path("/").files(List.of(item)).build());
        when(shareLinkService.getShareLinkInfo("share-1")).thenReturn(new ShareLinkResult());
        when(shareDownloadSignService.generate("share-1", "/a.txt")).thenReturn("share-sign");
        if (downloadAllowed) {
            when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("https://zfile.example");
        }

        service.getShareFileList("share-1", "/", null, null, "name", "asc");

        assertEquals("/api/share/download/share-1?path=/a.txt&sign=share-sign", item.getUrl());
        if (downloadAllowed && local) {
            assertEquals(item.getUrl() + "&download=true", item.getDownloadUrl());
        } else {
            assertNull(item.getDownloadUrl());
        }
    }

    @Nested
    @DisplayName("getShareFileList")
    class GetShareFileListTest {

        @Test
        @DisplayName("根路径访问应按分享上下文查询并增加访问次数")
        void getShareFileList_rootPath_shouldQueryAndIncrementAccessCount() throws Exception {
            ShareLink shareLink = createShareLink("pwd");
            FileItemResult item = createFileItem("a.txt");
            shareLink.setAllowBatchDownload(true);
            ShareLinkResult shareLinkResult = new ShareLinkResult();
            when(shareLinkService.getVisitableShareLink("share-1")).thenReturn(shareLink);
            when(fileQueryAppService.list(org.mockito.ArgumentMatchers.any(BrowseListAppRequest.class)))
                    .thenReturn(BrowseListCoreResult.builder()
                            .storageId(5)
                            .path("/")
                            .passwordPattern("/secret/**")
                            .files(List.of(item))
                            .build());
            when(shareLinkService.getShareLinkInfo("share-1")).thenReturn(shareLinkResult);
            when(shareDownloadSignService.generate("share-1", "/a.txt")).thenReturn("sign-value");

            ShareFileInfoResult result = service.getShareFileList("share-1", "/", "pwd",
                    "folderPwd", "name", "desc");

            assertEquals(List.of(item), result.getFileItemList());
            assertEquals("/", result.getCurrentPath());
            assertEquals("/secret/**", result.getPasswordPattern());
            assertSame(shareLinkResult, result.getShareLinkInfo());
            assertEquals(Map.of("preview", true, "download", true, "batchDownload", true, "packageDownload", false),
                    result.getPermission());
            assertEquals("/api/share/download/share-1?path=/a.txt&sign=sign-value", item.getUrl());
            verify(shareLinkService).incrementAccessCount("share-1");
            verify(thumbnailUrlIssuer).issueForShare(List.of(item), shareLink, "/");

            ArgumentCaptor<BrowseListAppRequest> captor = ArgumentCaptor.forClass(BrowseListAppRequest.class);
            verify(fileQueryAppService).list(captor.capture());
            assertEquals(BrowseSceneTypeEnum.SHARE, captor.getValue().getSceneType());
            assertEquals("local", captor.getValue().getStorageKey());
            assertEquals("/", captor.getValue().getPath());
            assertEquals("folderPwd", captor.getValue().getFolderPassword());
            assertEquals("/share/root", captor.getValue().getShareBasePath());
            assertEquals(20, captor.getValue().getShareUserId());
            assertEquals("[{\"name\":\"a.txt\",\"type\":\"FILE\"}]", captor.getValue().getShareItem());
        }

        @Test
        @DisplayName("非根路径访问不应增加访问次数")
        void getShareFileList_childPath_shouldNotIncrementAccessCount() throws Exception {
            ShareLink shareLink = createShareLink(null);
            when(shareLinkService.getVisitableShareLink("share-1")).thenReturn(shareLink);
            when(fileQueryAppService.list(org.mockito.ArgumentMatchers.any(BrowseListAppRequest.class)))
                    .thenReturn(BrowseListCoreResult.builder()
                            .storageId(5)
                            .path("/docs")
                            .files(List.of())
                            .build());
            when(shareLinkService.getShareLinkInfo("share-1")).thenReturn(new ShareLinkResult());

            service.getShareFileList("share-1", "/docs", null, null, null, null);

            verify(shareLinkService, never()).incrementAccessCount("share-1");
        }

        @Test
        @DisplayName("不允许预览和下载时不返回文件地址且不签发下载签名")
        void getShareFileList_contentForbidden_shouldClearUrls() throws Exception {
            ShareLink shareLink = createShareLink(null);
            shareLink.setAllowPreview(false);
            shareLink.setAllowDownload(false);
            FileItemResult file = createFileItem("a.txt");
            file.setUrl("https://storage.example/a.txt");
            FileItemResult folder = createFileItem("docs");
            folder.setType(FileTypeEnum.FOLDER);
            folder.setUrl("https://storage.example/docs");
            when(shareLinkService.getVisitableShareLink("share-1")).thenReturn(shareLink);
            when(fileQueryAppService.list(org.mockito.ArgumentMatchers.any(BrowseListAppRequest.class)))
                    .thenReturn(BrowseListCoreResult.builder()
                            .storageId(5)
                            .path("/")
                            .files(List.of(file, folder))
                            .build());
            when(shareLinkService.getShareLinkInfo("share-1")).thenReturn(new ShareLinkResult());

            ShareFileInfoResult result = service.getShareFileList("share-1", "/", null, null, null, null);

            assertNull(file.getUrl());
            assertNull(folder.getUrl());
            assertEquals(Map.of("preview", false, "download", false, "batchDownload", false, "packageDownload", false),
                    result.getPermission());
            verify(shareDownloadSignService, never()).generate("share-1", "/a.txt");
        }

        @Test
        @DisplayName("分享密码错误时应拒绝访问且不查询文件列表")
        void getShareFileList_wrongPassword_shouldThrow() throws Exception {
            when(shareLinkService.getVisitableShareLink("share-1")).thenReturn(createShareLink("pwd"));

            BizException exception = assertThrows(BizException.class,
                    () -> service.getShareFileList("share-1", "/docs", "bad-password", null, null, null));

            assertEquals(ErrorCode.BIZ_SHARE_PASSWORD_ERROR.getCode(), exception.getCode());
            verify(fileQueryAppService, never()).list(org.mockito.ArgumentMatchers.any());
            verify(shareLinkService).recordSharePasswordVerifyFail("share-1", "/docs", AuditLogSceneEnum.FILE_LIST);
        }

    }

    @Nested
    @DisplayName("getShareFileDownloadUrl")
    class GetShareFileDownloadUrlTest {

        @Test
        @DisplayName("规则生效后已创建的分享链接也不能下载受限文件")
        void getShareFileDownloadUrl_restrictedFile_shouldReject() throws Exception {
            acceptSign("/a.txt");
            when(shareLinkService.getValidShareLink("share-1")).thenReturn(createShareLink(null));
            doReturn(fileService).when(storageSourceResolver).getByStorageKey("local");
            when(fileService.getStorageId()).thenReturn(5);
            doThrow(new StorageSourceFileForbiddenAccessBizException(5, "/share/root/a.txt"))
                    .when(fileAccessRules).requireOperationAllowed(
                            20, 5, "/share/root/a.txt", FileTypeEnum.FILE);

            assertThrows(StorageSourceFileForbiddenAccessBizException.class,
                    () -> service.getShareFileDownloadUrl("share-1", "/a.txt", "sign", false));
            verify(shareLinkService, never()).incrementDownloadCount("share-1");
            verify(fileService, never()).getDownloadUrl("/share/root/a.txt");
        }

        @Test
        @DisplayName("应拼接分享根路径获取下载地址并增加下载次数")
        void getShareFileDownloadUrl_success_shouldUseShareBasePath() throws Exception {
            acceptSign("/a.txt");
            when(shareLinkService.getValidShareLink("share-1")).thenReturn(createShareLink(null));
            doReturn(fileService).when(storageSourceResolver).getByStorageKey("local");
            when(fileService.getDownloadUrl("/share/root/a.txt")).thenReturn("https://download.example/a.txt");
            ShareAccessContext.setShareAccess("share-1", "/share/root", 20);

            String result = service.getShareFileDownloadUrl("share-1", "/a.txt", "sign", false);

            assertEquals("https://download.example/a.txt", result);
            assertFalse(ShareAccessContext.isShareAccess());
            verify(shareLinkService).incrementDownloadCount("share-1");
        }

        @Test
        @DisplayName("分享文件夹下的子文件允许下载")
        void getShareFileDownloadUrl_sharedFolderChild_shouldAllow() throws Exception {
            acceptSign("/docs/a.txt");
            ShareLink shareLink = createShareLink(null);
            shareLink.setShareItem("[{\"name\":\"docs\",\"type\":\"FOLDER\"}]");
            when(shareLinkService.getValidShareLink("share-1")).thenReturn(shareLink);
            doReturn(fileService).when(storageSourceResolver).getByStorageKey("local");
            when(fileService.getDownloadUrl("/share/root/docs/a.txt"))
                    .thenReturn("https://download.example/docs/a.txt");

            String result = service.getShareFileDownloadUrl("share-1", "/docs/a.txt", "sign", false);

            assertEquals("https://download.example/docs/a.txt", result);
            verify(shareLinkService).incrementDownloadCount("share-1");
        }

        @ParameterizedTest(name = "preview={0}, download={1}")
        @CsvSource({"true, false", "false, true"})
        @DisplayName("允许预览或下载任一项时可以获取下载地址")
        void getShareFileDownloadUrl_previewOrDownload_shouldAllow(boolean preview, boolean download) throws Exception {
            acceptSign("/a.txt");
            ShareLink shareLink = createShareLink(null);
            shareLink.setAllowPreview(preview);
            shareLink.setAllowDownload(download);
            when(shareLinkService.getValidShareLink("share-1")).thenReturn(shareLink);
            doReturn(fileService).when(storageSourceResolver).getByStorageKey("local");
            when(fileService.getDownloadUrl("/share/root/a.txt")).thenReturn("https://download.example/a.txt");

            String result = service.getShareFileDownloadUrl("share-1", "/a.txt", "sign", false);

            assertEquals("https://download.example/a.txt", result);
        }

        @Test
        @DisplayName("不允许预览和下载时签名有效也拒绝获取下载地址")
        void getShareFileDownloadUrl_contentForbidden_shouldReject() throws Exception {
            acceptSign("/a.txt");
            ShareLink shareLink = createShareLink(null);
            shareLink.setAllowPreview(false);
            shareLink.setAllowDownload(false);
            when(shareLinkService.getValidShareLink("share-1")).thenReturn(shareLink);

            BizException exception = assertThrows(BizException.class,
                    () -> service.getShareFileDownloadUrl("share-1", "/a.txt", "sign", false));

            assertEquals(ErrorCode.BIZ_SHARE_CONTENT_FORBIDDEN.getCode(), exception.getCode());
            verifyNoInteractions(storageSourceResolver);
            verify(shareLinkService, never()).incrementDownloadCount("share-1");
        }

        @Test
        @DisplayName("下载签名无效时返回签名错误且不访问存储源")
        void getShareFileDownloadUrl_invalidSign_shouldReject() {
            when(shareLinkService.getValidShareLink("share-1")).thenReturn(createShareLink(null));
            when(shareDownloadSignService.validate("share-1", "/a.txt", "bad-sign")).thenReturn(false);

            BizException exception = assertThrows(BizException.class,
                    () -> service.getShareFileDownloadUrl("share-1", "/a.txt", "bad-sign", false));

            assertEquals(ErrorCode.BIZ_INVALID_SIGNATURE.getCode(), exception.getCode());
            verifyNoInteractions(storageSourceResolver);
        }

        @Test
        @DisplayName("未分享的同目录文件应拒绝下载")
        void getShareFileDownloadUrl_unsharedSibling_shouldThrow() throws Exception {
            acceptSign("/private.txt");
            when(shareLinkService.getValidShareLink("share-1")).thenReturn(createShareLink(null));
            ShareAccessContext.setShareAccess("share-1", "/share/root", 20);

            BizException exception = assertThrows(BizException.class,
                    () -> service.getShareFileDownloadUrl("share-1", "/private.txt", "sign", false));

            assertEquals(ErrorCode.BIZ_FILE_NOT_EXIST.getCode(), exception.getCode());
            assertFalse(ShareAccessContext.isShareAccess());
            verify(storageSourceResolver, never()).getByStorageKey("local");
            verify(shareLinkService, never()).incrementDownloadCount("share-1");
        }

    }

    @Nested
    @DisplayName("getShareFileItem")
    class GetShareFileItemTest {

        @Test
        @DisplayName("应按分享场景查询单文件并校验父目录密码")
        void getShareFileItem_success_shouldBuildShareItemRequest() throws Exception {
            ShareLink shareLink = createShareLink(null);
            FileItemResult item = createFileItem("a.txt");
            when(fileQueryAppService.getItem(org.mockito.ArgumentMatchers.any(BrowseItemAppRequest.class)))
                    .thenReturn(BrowseItemCoreResult.builder().fileItem(item).build());

            FileItemResult result = service.getShareFileItem(shareLink, "/docs/a.txt", "folderPwd");

            assertSame(item, result);
            ArgumentCaptor<BrowseItemAppRequest> captor = ArgumentCaptor.forClass(BrowseItemAppRequest.class);
            verify(fileQueryAppService).getItem(captor.capture());
            assertEquals(BrowseSceneTypeEnum.SHARE, captor.getValue().getSceneType());
            assertEquals("local", captor.getValue().getStorageKey());
            assertEquals("/docs/a.txt", captor.getValue().getPath());
            assertEquals("folderPwd", captor.getValue().getFolderPassword());
            assertEquals(true, captor.getValue().isVerifyParentFolderPassword());
            assertEquals("/share/root", captor.getValue().getShareBasePath());
        }

    }

    @Nested
    @DisplayName("getPreviewableShareLink")
    class GetPreviewableShareLinkTest {

        @Test
        @DisplayName("允许预览时返回校验密码后的分享")
        void getPreviewableShareLink_previewAllowed_shouldReturnShareLink() {
            ShareLink shareLink = createShareLink("pwd");
            when(shareLinkService.getVisitableShareLink("share-1")).thenReturn(shareLink);

            assertSame(shareLink, service.getPreviewableShareLink("share-1", "pwd"));
        }

        @Test
        @DisplayName("只允许下载时拒绝在线预览")
        void getPreviewableShareLink_previewForbidden_shouldReject() {
            ShareLink shareLink = createShareLink(null);
            shareLink.setAllowPreview(false);
            when(shareLinkService.getVisitableShareLink("share-1")).thenReturn(shareLink);

            BizException exception = assertThrows(BizException.class,
                    () -> service.getPreviewableShareLink("share-1", null));

            assertEquals(ErrorCode.BIZ_SHARE_PREVIEW_FORBIDDEN.getCode(), exception.getCode());
        }

    }

    @Nested
    @DisplayName("下层异常处理")
    class DownstreamExceptionTest {

        @Test
        @DisplayName("文件列表查询的非业务异常应包装为 41037 并保留原因")
        void getShareFileList_nonBizException_shouldWrap() throws Exception {
            RuntimeException cause = new RuntimeException("boom");
            when(shareLinkService.getVisitableShareLink("share-1")).thenReturn(createShareLink(null));
            when(fileQueryAppService.list(org.mockito.ArgumentMatchers.any(BrowseListAppRequest.class))).thenThrow(cause);

            BizException exception = assertThrows(BizException.class,
                    () -> service.getShareFileList("share-1", "/", null, null, null, null));

            assertWrapped(exception, "41037", "获取分享文件列表失败: boom", cause);
        }

        @Test
        @DisplayName("获取下载地址的业务异常保留原错误码和状态码，消息补充上下文")
        void getShareFileDownloadUrl_bizException_shouldKeepCodeAndStatus() throws Exception {
            acceptSign("/a.txt");
            BizException cause = new BizException(ErrorCode.BIZ_UNSUPPORTED_PROXY_DOWNLOAD);
            when(shareLinkService.getValidShareLink("share-1")).thenReturn(createShareLink(null));
            doReturn(fileService).when(storageSourceResolver).getByStorageKey("local");
            when(fileService.getDownloadUrl("/share/root/a.txt")).thenThrow(cause);

            BizException exception = assertThrows(BizException.class,
                    () -> service.getShareFileDownloadUrl("share-1", "/a.txt", "sign", false));

            assertWrapped(exception, cause.getCode(), "获取文件下载地址失败: " + cause.getMessage(), cause);
            assertEquals(cause.getHttpStatus(), exception.getHttpStatus());
        }

        @Test
        @DisplayName("获取下载地址的非业务异常应包装为 41038 并保留原因")
        void getShareFileDownloadUrl_exception_shouldWrap() throws Exception {
            acceptSign("/a.txt");
            RuntimeException cause = new RuntimeException("boom");
            when(shareLinkService.getValidShareLink("share-1")).thenReturn(createShareLink(null));
            doReturn(fileService).when(storageSourceResolver).getByStorageKey("local");
            when(fileService.getDownloadUrl("/share/root/a.txt")).thenThrow(cause);

            BizException exception = assertThrows(BizException.class,
                    () -> service.getShareFileDownloadUrl("share-1", "/a.txt", "sign", false));

            assertWrapped(exception, "41038", "获取文件下载地址失败: boom", cause);
        }

        @Test
        @DisplayName("文件项查询的非业务异常应包装为 41039 并保留原因")
        void getShareFileItem_nonBizException_shouldWrap() throws Exception {
            RuntimeException cause = new RuntimeException("boom");
            when(fileQueryAppService.getItem(org.mockito.ArgumentMatchers.any(BrowseItemAppRequest.class))).thenThrow(cause);

            BizException exception = assertThrows(BizException.class,
                    () -> service.getShareFileItem(createShareLink(null), "/a.txt", null));

            assertWrapped(exception, "41039", "获取文件信息失败: boom", cause);
        }

        @Test
        @DisplayName("文件列表查询的系统异常保留自身错误码原样抛出")
        void getShareFileList_systemException_shouldPropagate() throws Exception {
            SystemException cause = new SystemException(ErrorCode.SYSTEM_FOLDER_READ_FAILED);
            when(shareLinkService.getVisitableShareLink("share-1")).thenReturn(createShareLink(null));
            when(fileQueryAppService.list(org.mockito.ArgumentMatchers.any(BrowseListAppRequest.class))).thenThrow(cause);

            SystemException exception = assertThrows(SystemException.class,
                    () -> service.getShareFileList("share-1", "/", null, null, null, null));

            assertSame(cause, exception);
        }

        @Test
        @DisplayName("获取下载地址的系统异常保留自身错误码原样抛出")
        void getShareFileDownloadUrl_systemException_shouldPropagate() throws Exception {
            acceptSign("/a.txt");
            SystemException cause = new SystemException(ErrorCode.SYSTEM_FOLDER_READ_FAILED);
            when(shareLinkService.getValidShareLink("share-1")).thenReturn(createShareLink(null));
            doReturn(fileService).when(storageSourceResolver).getByStorageKey("local");
            when(fileService.getDownloadUrl("/share/root/a.txt")).thenThrow(cause);

            SystemException exception = assertThrows(SystemException.class,
                    () -> service.getShareFileDownloadUrl("share-1", "/a.txt", "sign", false));

            assertSame(cause, exception);
        }

        @Test
        @DisplayName("文件项查询的系统异常保留自身错误码原样抛出")
        void getShareFileItem_systemException_shouldPropagate() throws Exception {
            SystemException cause = new SystemException(ErrorCode.SYSTEM_FOLDER_READ_FAILED);
            when(fileQueryAppService.getItem(org.mockito.ArgumentMatchers.any(BrowseItemAppRequest.class))).thenThrow(cause);

            SystemException exception = assertThrows(SystemException.class,
                    () -> service.getShareFileItem(createShareLink(null), "/a.txt", null));

            assertSame(cause, exception);
        }

        private void assertWrapped(BizException exception, String code, String message, Throwable cause) {
            assertEquals(code, exception.getCode());
            assertEquals(message, exception.getMessage());
            assertSame(cause, exception.getCause());
        }

    }

    private ShareLink createShareLink(String password) {
        ShareLink shareLink = new ShareLink();
        shareLink.setShareKey("share-1");
        shareLink.setStorageKey("local");
        shareLink.setSharePath("/share/root");
        shareLink.setShareItem("[{\"name\":\"a.txt\",\"type\":\"FILE\"}]");
        shareLink.setUserId(20);
        shareLink.setPassword(password);
        shareLink.setAllowPreview(true);
        shareLink.setAllowDownload(true);
        return shareLink;
    }

    private FileItemResult createFileItem(String name) {
        FileItemResult fileItemResult = new FileItemResult();
        fileItemResult.setName(name);
        fileItemResult.setType(FileTypeEnum.FILE);
        return fileItemResult;
    }

}