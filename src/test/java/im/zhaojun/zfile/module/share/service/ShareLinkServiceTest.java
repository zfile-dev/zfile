package im.zhaojun.zfile.module.share.service;

import im.zhaojun.zfile.core.config.ZFileProperties;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import tools.jackson.databind.json.JsonMapper;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.biz.StorageSourceFileForbiddenAccessBizException;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.model.enums.AuditLogSceneEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.onlyoffice.context.OnlyOfficeCallbackContext;
import im.zhaojun.zfile.module.share.convert.ShareLinkConvert;
import im.zhaojun.zfile.module.share.mapper.ShareLinkMapper;
import im.zhaojun.zfile.module.share.model.dto.ShareEntryDTO;
import im.zhaojun.zfile.module.share.model.dto.SharePermissionDTO;
import im.zhaojun.zfile.module.share.model.entity.ShareLink;
import im.zhaojun.zfile.module.share.model.enums.ShareEntryTypeEnum;
import im.zhaojun.zfile.module.share.model.enums.ShareTypeEnum;
import im.zhaojun.zfile.module.share.model.request.CreateShareLinkRequest;
import im.zhaojun.zfile.module.share.model.request.ShareLinkListRequest;
import im.zhaojun.zfile.module.share.model.result.CreateShareLinkResult;
import im.zhaojun.zfile.module.share.model.result.ShareLinkResult;
import im.zhaojun.zfile.testutil.StorageSourceContextTestSupport;
import im.zhaojun.zfile.testutil.ZFileAuthUtilTestSupport;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.IStorageParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.StoragePermissionService;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.user.model.entity.User;
import im.zhaojun.zfile.module.user.service.UserQueryService;
import im.zhaojun.zfile.module.user.service.UserService;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * {@link ShareLinkService} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ShareLinkService 单元测试")
class ShareLinkServiceTest {

    @Mock
    private ShareLinkMapper shareLinkMapper;

    @Mock
    private ShareLinkQueryService shareLinkQueryService;

    @Mock
    private ShareLinkCommandService shareLinkCommandService;

    @Mock
    private StorageSourceService storageSourceService;

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private UserStorageSourceService userStorageSourceService;

    @Mock
    private UserService userService;

    @Mock
    private ShareLinkConvert shareLinkConvert;

    @Mock
    private AuditLogService auditLogService;

    @Mock
    private StoragePermissionService storagePermissionService;

    @Mock
    private SharePermissionService sharePermissionService;

    @Mock
    private DemoShareService demoShareService;

    @Spy
    private ZFileProperties zFileProperties = new ZFileProperties();

    @InjectMocks
    private ShareLinkService shareLinkService;

    private Object previousUserQueryService;

    private boolean userQueryServiceInstalled;

    @AfterEach
    void tearDown() {
        StorageSourceContextTestSupport.clear();
        OnlyOfficeCallbackContext.clear();
        if (userQueryServiceInstalled) {
            ZFileAuthUtilTestSupport.restore(previousUserQueryService);
        }
    }

    /**
     * 让 {@link ZFileAuthUtil} 查询当前用户时使用未打桩的替身，不经 SpringUtil 查找。
     */
    private void installUserQueryService() {
        previousUserQueryService = ZFileAuthUtilTestSupport.install(mock(UserQueryService.class));
        userQueryServiceInstalled = true;
    }

    @Nested
    @DisplayName("createShareLink")
    class CreateShareLinkTest {

        @ParameterizedTest
        @CsvSource({"1,local", "27,archive"})
        @DisplayName("演示分享在请求指定的存储源上校验并按客户端额度创建")
        void createDemoShareOnRequestedStorage(int storageId, String storageKey) {
            zFileProperties.setDemoSite(true);
            installUserQueryService();
            OnlyOfficeCallbackContext.set(20, "/");
            StorageSourceContextTestSupport.register(storageKey, storageId, new DummyFileService(storageId, "/"));
            when(storageSourceService.existByStorageKey(storageKey)).thenReturn(true);
            when(sharePermissionService.resolveForCreate(20, storageId, null))
                    .thenReturn(new SharePermissionDTO(true, true, false, false));
            CreateShareLinkRequest request = createRequest(null);
            request.setStorageKey(storageKey);
            MockHttpServletRequest httpRequest = new MockHttpServletRequest();
            httpRequest.setRemoteAddr("192.0.2.27");
            var previous = RequestContextHolder.getRequestAttributes();
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(httpRequest));
            try {
                shareLinkService.createShareLink(request);
                verify(demoShareService).validate(request);
                ArgumentCaptor<ShareLink> saved = ArgumentCaptor.forClass(ShareLink.class);
                verify(demoShareService).insert(saved.capture(), org.mockito.ArgumentMatchers.eq("192.0.2.27"));
                assertEquals(storageKey, saved.getValue().getStorageKey());
            } finally {
                RequestContextHolder.setRequestAttributes(previous);
            }
        }

        @Test
        @DisplayName("禁止操作的文件不能通过带空格的名称创建分享")
        void createShareLink_restrictedEntry_shouldNotPersist() throws Exception {
            StorageSourceContextTestSupport.register("local", 1, new DummyFileService(1, "/users/demo/"));
            when(storageSourceService.existByStorageKey("local")).thenReturn(true);
            doThrow(new StorageSourceFileForbiddenAccessBizException(1, "/users/demo/docs/report.pdf"))
                    .when(storagePermissionService).checkFilePath(
                            1, "/users/demo/docs/report.pdf", im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum.FILE);

            assertThrows(StorageSourceFileForbiddenAccessBizException.class,
                    () -> shareLinkService.createShareLink(createRequest(null)));
            verify(shareLinkMapper, never()).insert(org.mockito.ArgumentMatchers.<ShareLink>any());
        }

        @Test
        @DisplayName("自定义分享 key 无权限时应拒绝创建")
        void createShareLink_customKeyNoPermission_shouldThrow() {
            installUserQueryService();
            OnlyOfficeCallbackContext.set(20, "/users/demo/");
            when(storageSourceService.findIdByKey("local")).thenReturn(1);
            when(userStorageSourceService.hasCurrentUserEnabledStorageOperatorPermission(
                    1, FileOperatorTypeEnum.CUSTOM_SHARE_KEY)).thenReturn(false);

            BizException exception = assertThrows(BizException.class,
                    () -> shareLinkService.createShareLink(createRequest("abc123")));

            assertEquals(ErrorCode.NO_CUSTOM_SHARE_LINK_KEY_PERMISSION.getCode(), exception.getCode());
            verify(shareLinkMapper, never()).insert(org.mockito.ArgumentMatchers.<ShareLink>any());
        }

        @Test
        @DisplayName("自定义分享 key 已存在时应拒绝创建")
        void createShareLink_customKeyDuplicate_shouldThrow() {
            installUserQueryService();
            OnlyOfficeCallbackContext.set(20, "/users/demo/");
            when(storageSourceService.findIdByKey("local")).thenReturn(1);
            when(userStorageSourceService.hasCurrentUserEnabledStorageOperatorPermission(
                    1, FileOperatorTypeEnum.CUSTOM_SHARE_KEY)).thenReturn(true);
            when(shareLinkQueryService.getByShareKey("abc123")).thenReturn(new ShareLink());

            BizException exception = assertThrows(BizException.class,
                    () -> shareLinkService.createShareLink(createRequest("abc123")));

            assertEquals(ErrorCode.BIZ_SHARE_LINK_KEY_ALREADY_EXIST.getCode(), exception.getCode());
            verify(shareLinkMapper, never()).insert(org.mockito.ArgumentMatchers.<ShareLink>any());
        }

        @Test
        @DisplayName("自定义 key 有权限时应保存绝对分享路径并规范化分享条目")
        void createShareLink_customKeyAllowed_shouldPersistNormalizedShareLink() throws Exception {
            installUserQueryService();
            OnlyOfficeCallbackContext.set(20, "/users/demo/");
            StorageSourceContextTestSupport.register("local", 1, new DummyFileService(1, "/users/demo/"));
            when(storageSourceService.findIdByKey("local")).thenReturn(1);
            when(userStorageSourceService.hasCurrentUserEnabledStorageOperatorPermission(
                    1, FileOperatorTypeEnum.CUSTOM_SHARE_KEY)).thenReturn(true);
            when(shareLinkQueryService.getByShareKey("abc123")).thenReturn(null);
            when(storageSourceService.existByStorageKey("local")).thenReturn(true);
            stubCreatorPermission();

            CreateShareLinkResult result = shareLinkService.createShareLink(createRequest("abc123"));

            assertEquals("abc123", result.getShareKey());

            ArgumentCaptor<ShareLink> captor = ArgumentCaptor.forClass(ShareLink.class);
            verify(shareLinkMapper).insert(captor.capture());
            ShareLink saved = captor.getValue();
            assertEquals("/users/demo/docs", saved.getSharePath());
            assertEquals(20, saved.getUserId());
            List<ShareEntryDTO> entries = JsonUtil.parseArray(saved.getShareItem(), ShareEntryDTO.class);
            assertEquals("report.pdf", entries.get(0).getName());
            assertEquals(ShareEntryTypeEnum.FILE, entries.get(0).getType());
        }

        @Test
        @DisplayName("只分享一个文件夹时以该文件夹为分享根目录且不保存条目")
        void createShareLink_singleFolder_shouldUseFolderAsRoot() throws Exception {
            installUserQueryService();
            OnlyOfficeCallbackContext.set(20, "/users/demo/");
            StorageSourceContextTestSupport.register("local", 1, new DummyFileService(1, "/users/demo/"));
            when(storageSourceService.existByStorageKey("local")).thenReturn(true);
            stubCreatorPermission();

            CreateShareLinkRequest request = createRequest(null);
            request.setShareType(ShareTypeEnum.FOLDER);
            request.setShareEntries(List.of(new ShareEntryDTO(" reports ", ShareEntryTypeEnum.FOLDER)));
            shareLinkService.createShareLink(request);

            ArgumentCaptor<ShareLink> captor = ArgumentCaptor.forClass(ShareLink.class);
            verify(shareLinkMapper).insert(captor.capture());
            assertEquals("/users/demo/docs/reports", captor.getValue().getSharePath());
            assertEquals("[]", captor.getValue().getShareItem());
            verify(storagePermissionService).checkFilePath(1, "/users/demo/docs/reports",
                    im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum.FOLDER);
        }

        @Test
        @DisplayName("应写入按当前用户和存储源解析后的分享权限")
        void createShareLink_permission_shouldResolveForCurrentUserAndPersist() throws Exception {
            installUserQueryService();
            OnlyOfficeCallbackContext.set(20, "/users/demo/");
            StorageSourceContextTestSupport.register("local", 1, new DummyFileService(1, "/users/demo/"));
            when(storageSourceService.existByStorageKey("local")).thenReturn(true);
            SharePermissionDTO requested = new SharePermissionDTO(false, true, false, true);
            SharePermissionDTO resolved = new SharePermissionDTO(true, false, false, false);
            when(sharePermissionService.resolveForCreate(20, 1, requested)).thenReturn(resolved);

            CreateShareLinkRequest request = createRequest(null);
            request.setPermission(requested);
            shareLinkService.createShareLink(request);

            ArgumentCaptor<ShareLink> captor = ArgumentCaptor.forClass(ShareLink.class);
            verify(shareLinkMapper).insert(captor.capture());
            assertEquals(resolved, SharePermissionService.of(captor.getValue()));
        }

        @Test
        @DisplayName("请求的分享权限校验失败时拒绝创建且不持久化")
        void createShareLink_permissionRejected_shouldNotPersist() throws Exception {
            installUserQueryService();
            OnlyOfficeCallbackContext.set(20, "/users/demo/");
            StorageSourceContextTestSupport.register("local", 1, new DummyFileService(1, "/users/demo/"));
            when(storageSourceService.existByStorageKey("local")).thenReturn(true);
            SharePermissionDTO requested = new SharePermissionDTO(true, true, true, true);
            when(sharePermissionService.resolveForCreate(20, 1, requested))
                    .thenThrow(new BizException(ErrorCode.BIZ_SHARE_PERMISSION_EXCEED));

            CreateShareLinkRequest request = createRequest(null);
            request.setPermission(requested);

            assertThrows(BizException.class, () -> shareLinkService.createShareLink(request));
            verify(shareLinkMapper, never()).insert(org.mockito.ArgumentMatchers.<ShareLink>any());
        }

        @Test
        @DisplayName("ignoreFolderPassword=true 且用户有权限时应持久化 true")
        void createShareLink_ignoreFolderPassword_withPermission_persistsTrue() throws Exception {
            installUserQueryService();
            OnlyOfficeCallbackContext.set(20, "/users/demo/");
            StorageSourceContextTestSupport.register("local", 1, new DummyFileService(1, "/users/demo/"));
            when(storageSourceService.findIdByKey("local")).thenReturn(1);
            when(storageSourceService.existByStorageKey("local")).thenReturn(true);
            stubCreatorPermission();
            when(userStorageSourceService.hasUserStorageOperatorPermission(
                    20, 1, FileOperatorTypeEnum.IGNORE_SHARE_FOLDER_PASSWORD)).thenReturn(true);

            CreateShareLinkRequest request = createRequest(null);
            request.setIgnoreFolderPassword(true);
            shareLinkService.createShareLink(request);

            ArgumentCaptor<ShareLink> captor = ArgumentCaptor.forClass(ShareLink.class);
            verify(shareLinkMapper).insert(captor.capture());
            assertEquals(Boolean.TRUE, captor.getValue().getIgnoreFolderPassword());
        }

        @Test
        @DisplayName("ignoreFolderPassword=true 但用户无权限时应降级为 false 不抛错")
        void createShareLink_ignoreFolderPassword_withoutPermission_degradesToFalse() throws Exception {
            installUserQueryService();
            OnlyOfficeCallbackContext.set(20, "/users/demo/");
            StorageSourceContextTestSupport.register("local", 1, new DummyFileService(1, "/users/demo/"));
            when(storageSourceService.findIdByKey("local")).thenReturn(1);
            when(storageSourceService.existByStorageKey("local")).thenReturn(true);
            stubCreatorPermission();
            when(userStorageSourceService.hasUserStorageOperatorPermission(
                    20, 1, FileOperatorTypeEnum.IGNORE_SHARE_FOLDER_PASSWORD)).thenReturn(false);

            CreateShareLinkRequest request = createRequest(null);
            request.setIgnoreFolderPassword(true);
            shareLinkService.createShareLink(request);

            ArgumentCaptor<ShareLink> captor = ArgumentCaptor.forClass(ShareLink.class);
            verify(shareLinkMapper).insert(captor.capture());
            assertEquals(Boolean.FALSE, captor.getValue().getIgnoreFolderPassword());
        }

        @Test
        @DisplayName("ignoreFolderPassword=null 时应持久化 false 且不查权限")
        void createShareLink_ignoreFolderPassword_null_persistsFalse() throws Exception {
            installUserQueryService();
            OnlyOfficeCallbackContext.set(20, "/users/demo/");
            StorageSourceContextTestSupport.register("local", 1, new DummyFileService(1, "/users/demo/"));
            when(storageSourceService.existByStorageKey("local")).thenReturn(true);
            stubCreatorPermission();

            CreateShareLinkRequest request = createRequest(null);
            request.setIgnoreFolderPassword(null);
            shareLinkService.createShareLink(request);

            ArgumentCaptor<ShareLink> captor = ArgumentCaptor.forClass(ShareLink.class);
            verify(shareLinkMapper).insert(captor.capture());
            assertEquals(Boolean.FALSE, captor.getValue().getIgnoreFolderPassword());
            verify(userStorageSourceService, never()).hasUserStorageOperatorPermission(
                    org.mockito.ArgumentMatchers.anyInt(),
                    org.mockito.ArgumentMatchers.anyInt(),
                    org.mockito.ArgumentMatchers.any(FileOperatorTypeEnum.class));
        }

    }

    @Nested
    @DisplayName("getValidShareLink")
    class GetValidShareLinkTest {

        @Test
        @DisplayName("分享已过期时应抛出业务异常")
        void getValidShareLink_expired_shouldThrowBizException() {
            ShareLink shareLink = createShareLinkEntity();
            shareLink.setExpireDate(new Date(System.currentTimeMillis() - 60_000));
            when(shareLinkQueryService.getByShareKey("share1")).thenReturn(shareLink);

            BizException exception = assertThrows(BizException.class,
                    () -> shareLinkService.getValidShareLink("share1"));

            assertEquals(ErrorCode.BIZ_SHARE_LINK_EXPIRED.getCode(), exception.getCode());
        }

    }

    @Nested
    @DisplayName("getVisitableShareLink")
    class GetVisitableShareLinkTest {

        @Test
        @DisplayName("关闭匿名访问时未登录访客需先登录且不查询分享")
        void getVisitableShareLink_anonymousDisabledAndNotLogin_shouldRequireLogin() {
            stubShareAllowAnonymous(false);

            BizException exception = assertThrows(BizException.class,
                    () -> shareLinkService.getVisitableShareLink("share1"));

            assertEquals(ErrorCode.BIZ_SHARE_LOGIN_REQUIRED.getCode(), exception.getCode());
            verifyNoInteractions(shareLinkQueryService);
        }

        @Test
        @DisplayName("关闭匿名访问时已登录用户可以访问分享")
        void getVisitableShareLink_anonymousDisabledAndLogin_shouldReturnShareLink() {
            OnlyOfficeCallbackContext.set(20, "/users/demo/");
            stubShareAllowAnonymous(false);
            ShareLink shareLink = createShareLinkEntity();
            when(shareLinkQueryService.getByShareKey("share1")).thenReturn(shareLink);

            assertSame(shareLink, shareLinkService.getVisitableShareLink("share1"));
        }

        @Test
        @DisplayName("允许匿名访问时未登录访客可以访问分享")
        void getVisitableShareLink_anonymousAllowed_shouldReturnShareLink() {
            stubShareAllowAnonymous(true);
            ShareLink shareLink = createShareLinkEntity();
            when(shareLinkQueryService.getByShareKey("share1")).thenReturn(shareLink);

            assertSame(shareLink, shareLinkService.getVisitableShareLink("share1"));
        }

    }

    @Nested
    @DisplayName("verifyPassword")
    class VerifyPasswordTest {

        @Test
        @DisplayName("分享密码错误时应记录失败审计且不包含明文密码")
        void verifyPassword_wrongPassword_shouldRecordAuditWithoutRawPassword() {
            stubShareAllowAnonymous(true);
            ShareLink shareLink = createShareLinkEntity();
            when(shareLinkQueryService.getByShareKey("share1")).thenReturn(shareLink);

            boolean result = shareLinkService.verifyPassword("share1", "bad-password");

            assertFalse(result);
            ArgumentCaptor<Object> detailCaptor = ArgumentCaptor.forClass(Object.class);
            verify(auditLogService).fail(org.mockito.ArgumentMatchers.eq(AuditLogActionEnum.SHARE_PASSWORD_VERIFY_FAIL),
                    org.mockito.ArgumentMatchers.eq("SHARE"),
                    org.mockito.ArgumentMatchers.eq("share1"),
                    org.mockito.ArgumentMatchers.eq("share1"),
                    org.mockito.ArgumentMatchers.eq("分享密码校验失败"),
                    detailCaptor.capture());
            @SuppressWarnings("unchecked")
            Map<String, Object> detail = (Map<String, Object>) detailCaptor.getValue();
            assertEquals("share1", detail.get("shareKey"));
            assertEquals(AuditLogSceneEnum.VERIFY.getValue(), detail.get("scene"));
            assertFalse(detail.toString().contains("bad-password"));
            assertFalse(detail.toString().contains("pwd123"));
        }

    }

    @Nested
    @DisplayName("adminShareList")
    class AdminShareListTest {

        @Test
        @DisplayName("管理员列表返回分享密码原文（受众为管理员）")
        void getAdminShareList_shouldIncludePassword() throws Exception {
            ShareLink shareLink = createShareLinkEntity();
            ShareLinkResult shareLinkResult = createShareLinkResult("pwd123");
            Page<ShareLink> page = new Page<>(1, 10, 1);
            page.setRecords(List.of(shareLink));
            when(shareLinkMapper.selectPage(any(), any())).thenReturn(page);
            when(shareLinkConvert.toShareLinkResult(shareLink)).thenReturn(shareLinkResult);

            Page<ShareLinkResult> result = shareLinkService.getAdminShareList(new ShareLinkListRequest());

            assertEquals("pwd123", result.getRecords().getFirst().getPassword());
            String json = JsonMapper.builderWithJackson2Defaults().build().writeValueAsString(result.getRecords());
            assertTrue(json.contains("pwd123"));
        }

        @Test
        @DisplayName("管理员列表按创建者 ID 回填用户名和昵称，用户不存在时只保留 ID")
        void getAdminShareList_shouldJoinCreatorInfo() {
            ShareLink ownedLink = createShareLinkEntity();
            ownedLink.setUserId(7);
            ShareLink orphanLink = createShareLinkEntity();
            orphanLink.setUserId(8);
            Page<ShareLink> page = new Page<>(1, 10, 2);
            page.setRecords(List.of(ownedLink, orphanLink));
            when(shareLinkMapper.selectPage(any(), any())).thenReturn(page);
            when(shareLinkConvert.toShareLinkResult(any())).thenAnswer(invocation -> createShareLinkResult(null));
            User creator = new User();
            creator.setId(7);
            creator.setUsername("alice");
            creator.setNickname("Alice");
            when(userService.mapByIds(List.of(7, 8))).thenReturn(Map.of(7, creator));

            List<ShareLinkResult> records = shareLinkService.getAdminShareList(new ShareLinkListRequest()).getRecords();

            assertEquals(7, records.get(0).getUserId());
            assertEquals("alice", records.get(0).getUsername());
            assertEquals("Alice", records.get(0).getNickname());
            assertEquals(8, records.get(1).getUserId());
            assertNull(records.get(1).getUsername());
            assertNull(records.get(1).getNickname());
        }

        @ParameterizedTest
        @CsvSource({"unknown, all", "all, maybe"})
        @DisplayName("状态或忽略文件夹密码筛选值不受支持时拒绝请求且不查询数据库")
        void getAdminShareList_unsupportedFilter_shouldReject(String status, String ignoreFolderPassword) {
            ShareLinkListRequest request = new ShareLinkListRequest();
            request.setStatus(status);
            request.setIgnoreFolderPassword(ignoreFolderPassword);

            BizException exception = assertThrows(BizException.class, () -> shareLinkService.getAdminShareList(request));

            assertEquals(ErrorCode.BIZ_BAD_REQUEST.getCode(), exception.getCode());
            verifyNoInteractions(shareLinkMapper);
        }

        @Test
        @DisplayName("管理员导出返回分享密码")
        void getAdminShareExportList_shouldIncludePassword() {
            ShareLink shareLink = createShareLinkEntity();
            ShareLinkResult shareLinkResult = createShareLinkResult("pwd123");
            when(shareLinkMapper.selectList(any())).thenReturn(List.of(shareLink));
            when(shareLinkConvert.toShareLinkResult(shareLink)).thenReturn(shareLinkResult);

            List<ShareLinkResult> result = shareLinkService.getAdminShareExportList(new ShareLinkListRequest());

            assertEquals("pwd123", result.getFirst().getPassword());
        }

        @Test
        @DisplayName("用户导出不返回分享密码")
        void getUserShareExportList_shouldMaskPassword() {
            installUserQueryService();
            ShareLink shareLink = createShareLinkEntity();
            ShareLinkResult shareLinkResult = createShareLinkResult("pwd123");
            when(shareLinkMapper.selectList(any())).thenReturn(List.of(shareLink));
            when(shareLinkConvert.toShareLinkResult(shareLink)).thenReturn(shareLinkResult);

            List<ShareLinkResult> result = shareLinkService.getUserShareExportList(new ShareLinkListRequest());

            assertEquals(1, result.size());
            assertNull(result.getFirst().getPassword());
        }

    }

    @Nested
    @DisplayName("sharePasswordOutput")
    class SharePasswordOutputTest {

        @Test
        @DisplayName("用户列表 JSON 返回分享密码原文（受众为分享所有者）")
        void getUserShareList_jsonShouldIncludePassword() throws Exception {
            installUserQueryService();
            OnlyOfficeCallbackContext.set(20, "/users/demo/");
            ShareLink shareLink = createShareLinkEntity();
            ShareLinkResult shareLinkResult = createShareLinkResult("pwd123");
            Page<ShareLink> page = new Page<>(1, 10, 1);
            page.setRecords(List.of(shareLink));
            when(shareLinkMapper.selectPage(any(), any())).thenReturn(page);
            when(shareLinkConvert.toShareLinkResult(shareLink)).thenReturn(shareLinkResult);

            Page<ShareLinkResult> result = shareLinkService.getUserShareList(new ShareLinkListRequest());

            assertEquals("pwd123", result.getRecords().getFirst().getPassword());
            String json = JsonMapper.builderWithJackson2Defaults().build().writeValueAsString(result.getRecords());
            assertTrue(json.contains("pwd123"));
        }

        @Test
        @DisplayName("分享信息 JSON 不序列化分享密码")
        void getShareLinkInfo_jsonShouldNotIncludePassword() throws Exception {
            stubShareAllowAnonymous(true);
            ShareLink shareLink = createShareLinkEntity();
            ShareLinkResult shareLinkResult = createShareLinkResult("pwd123");
            when(shareLinkQueryService.getByShareKey("share1")).thenReturn(shareLink);
            when(shareLinkConvert.toShareLinkResult(shareLink)).thenReturn(shareLinkResult);

            ShareLinkResult result = shareLinkService.getShareLinkInfo("share1");

            assertNull(result.getPassword());
            String json = JsonMapper.builderWithJackson2Defaults().build().writeValueAsString(result);
            assertFalse(json.contains("pwd123"));
        }

    }

    private void stubCreatorPermission() {
        when(sharePermissionService.resolveForCreate(20, 1, null))
                .thenReturn(new SharePermissionDTO(true, true, false, false));
    }

    private void stubShareAllowAnonymous(boolean allow) {
        SystemConfigDTO systemConfig = new SystemConfigDTO();
        systemConfig.setShareAllowAnonymous(allow);
        when(systemConfigService.getSystemConfig()).thenReturn(systemConfig);
    }

    private CreateShareLinkRequest createRequest(String shareKey) {
        CreateShareLinkRequest request = new CreateShareLinkRequest();
        request.setStorageKey("local");
        request.setSharePath("/docs");
        request.setShareKey(shareKey);
        request.setShareType(ShareTypeEnum.FILE);
        request.setPassword("pwd");
        request.setShareEntries(List.of(new ShareEntryDTO(" report.pdf ", ShareEntryTypeEnum.FILE)));
        return request;
    }

    private ShareLink createShareLinkEntity() {
        ShareLink shareLink = new ShareLink();
        shareLink.setShareKey("share1");
        shareLink.setPassword("pwd123");
        shareLink.setStorageKey("");
        shareLink.setShareItem("[]");
        shareLink.setCreateDate(new Date());
        return shareLink;
    }

    private ShareLinkResult createShareLinkResult(String password) {
        ShareLinkResult result = new ShareLinkResult();
        result.setShareKey("share1");
        result.setPassword(password);
        return result;
    }


    private static class DummyFileService extends AbstractBaseFileService<DummyStorageParam> {

        private final String basePath;

        DummyFileService(Integer storageId, String basePath) {
            this.storageId = storageId;
            this.basePath = basePath;
            this.isInitialized = true;
        }

        @Override
        public void init() {
        }

        @Override
        public StorageSourceMetadata getStorageSourceMetadata() {
            return new StorageSourceMetadata();
        }

        @Override
        public String getCurrentUserBasePath() {
            return basePath;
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

    private static class DummyStorageParam implements IStorageParam {
    }

}