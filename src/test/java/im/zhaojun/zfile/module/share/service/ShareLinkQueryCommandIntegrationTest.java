package im.zhaojun.zfile.module.share.service;

import im.zhaojun.zfile.core.config.redis.RedisRuntimeMode;
import im.zhaojun.zfile.core.config.datasource.DataSourceBeanPostProcessor;
import im.zhaojun.zfile.core.config.spring.SpringCacheConfig;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.share.mapper.ShareLinkMapper;
import im.zhaojun.zfile.module.share.model.dto.SharePermissionDTO;
import im.zhaojun.zfile.module.share.model.entity.ShareLink;
import im.zhaojun.zfile.module.share.model.enums.ShareTypeEnum;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.user.service.UserQueryService;
import im.zhaojun.zfile.module.user.service.UserService;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import im.zhaojun.zfile.testutil.ZFileAuthUtilTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * ShareLink 查询/命令缓存集成测试。
 *
 * @author zhaojun
 */
@SpringBootTest(
        classes = ShareLinkQueryCommandIntegrationTest.TestApplication.class,
        webEnvironment = WebEnvironment.NONE)
@ActiveProfiles("test")
@DisplayName("ShareLink 查询命令集成测试")
class ShareLinkQueryCommandIntegrationTest {

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @MapperScan("im.zhaojun.zfile.module.share.mapper")
    @Import({
            DataSourceBeanPostProcessor.class,
            SpringCacheConfig.class,
            RedisRuntimeMode.class,
            ShareLinkQueryService.class,
            ShareLinkCommandService.class,
            SharePermissionService.class
    })
    static class TestApplication {
    }

    @Autowired
    private ShareLinkQueryService shareLinkQueryService;

    @Autowired
    private ShareLinkCommandService shareLinkCommandService;

    @Autowired
    private ShareLinkMapper shareLinkMapper;

    @Autowired
    private CacheManager cacheManager;

    @MockitoBean
    private UserService userService;

    @MockitoBean
    private AuditLogService auditLogService;

    @MockitoBean
    private UserStorageSourceService userStorageSourceService;

    @MockitoBean
    private StorageSourceService storageSourceService;

    private static final String TEST_SHARE_KEY = "test-del";

    private static final String TEST_SHARE_KEY_TWO = "test-del-2";

    private Object previousUserQueryService;

    @BeforeEach
    void setUp() {
        previousUserQueryService = ZFileAuthUtilTestSupport.install(null);
        clearCacheAndData();
    }

    @AfterEach
    void tearDown() {
        clearCacheAndData();
        ZFileAuthUtilTestSupport.restore(previousUserQueryService);
    }

    @Nested
    @DisplayName("缓存失效")
    class CacheEvictTest {

        @Test
        @DisplayName("删除后再次查询应命中空结果")
        void getByShareKey_afterDelete_shouldMissCache() {
            ShareLink shareLink = createShareLink(TEST_SHARE_KEY);
            shareLinkMapper.insert(shareLink);

            ShareLink cachedBefore = shareLinkQueryService.getByShareKey(TEST_SHARE_KEY);
            assertEquals(TEST_SHARE_KEY, cachedBefore.getShareKey());

            shareLinkCommandService.deleteShareLink(TEST_SHARE_KEY);

            ShareLink cachedAfter = shareLinkQueryService.getByShareKey(TEST_SHARE_KEY);
            assertNull(cachedAfter);
        }

        @Test
        @DisplayName("批量删除后应清理缓存并删除对应分享")
        void getByShareKey_afterBatchDelete_shouldMissCache() {
            shareLinkMapper.insert(createShareLink(TEST_SHARE_KEY));
            shareLinkMapper.insert(createShareLink(TEST_SHARE_KEY_TWO));

            assertEquals(TEST_SHARE_KEY, shareLinkQueryService.getByShareKey(TEST_SHARE_KEY).getShareKey());
            assertEquals(TEST_SHARE_KEY_TWO, shareLinkQueryService.getByShareKey(TEST_SHARE_KEY_TWO).getShareKey());

            shareLinkCommandService.deleteBatchByShareKeys(List.of(
                    " " + TEST_SHARE_KEY + " ",
                    TEST_SHARE_KEY,
                    TEST_SHARE_KEY_TWO,
                    ""));

            assertNull(shareLinkQueryService.getByShareKey(TEST_SHARE_KEY));
            assertNull(shareLinkQueryService.getByShareKey(TEST_SHARE_KEY_TWO));
        }

    }

    @Nested
    @DisplayName("清空全部分享")
    class DeleteAllLinksTest {

        @Test
        @DisplayName("匿名用户清空本人全部分享应被拒绝且不删除任何数据")
        void deleteAllLinksByUserId_anonymous_shouldRejectAndKeepData() {
            shareLinkMapper.insert(createShareLink(TEST_SHARE_KEY));

            BizException exception = assertThrows(BizException.class,
                    () -> shareLinkCommandService.deleteAllLinksByUserId(UserConstant.ANONYMOUS_ID));

            assertEquals(ErrorCode.BIZ_UNAUTHORIZED.getCode(), exception.getCode());
            assertEquals(TEST_SHARE_KEY,
                    shareLinkQueryService.getByShareKey(TEST_SHARE_KEY).getShareKey());
        }

        @Test
        @DisplayName("userId 为 null 清空本人全部分享应被拒绝")
        void deleteAllLinksByUserId_nullUserId_shouldReject() {
            BizException exception = assertThrows(BizException.class,
                    () -> shareLinkCommandService.deleteAllLinksByUserId(null));

            assertEquals(ErrorCode.BIZ_UNAUTHORIZED.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("清空本人全部分享只删自己的并清理缓存")
        void deleteAllLinksByUserId_shouldOnlyDeleteOwnAndEvictCache() {
            shareLinkMapper.insert(createShareLink(TEST_SHARE_KEY, 100));
            shareLinkMapper.insert(createShareLink(TEST_SHARE_KEY_TWO, 200));

            // 预热缓存
            assertEquals(TEST_SHARE_KEY,
                    shareLinkQueryService.getByShareKey(TEST_SHARE_KEY).getShareKey());
            assertEquals(TEST_SHARE_KEY_TWO,
                    shareLinkQueryService.getByShareKey(TEST_SHARE_KEY_TWO).getShareKey());

            int deleted = shareLinkCommandService.deleteAllLinksByUserId(100);

            assertEquals(1, deleted);
            assertNull(shareLinkQueryService.getByShareKey(TEST_SHARE_KEY));
            assertEquals(TEST_SHARE_KEY_TWO,
                    shareLinkQueryService.getByShareKey(TEST_SHARE_KEY_TWO).getShareKey());
        }

        @Test
        @DisplayName("清空全站全部分享应删除所有并清理缓存")
        void deleteAllLinks_shouldDeleteAllAndEvictCache() {
            shareLinkMapper.insert(createShareLink(TEST_SHARE_KEY, 100));
            shareLinkMapper.insert(createShareLink(TEST_SHARE_KEY_TWO, 200));

            // 预热缓存
            assertEquals(TEST_SHARE_KEY,
                    shareLinkQueryService.getByShareKey(TEST_SHARE_KEY).getShareKey());
            assertEquals(TEST_SHARE_KEY_TWO,
                    shareLinkQueryService.getByShareKey(TEST_SHARE_KEY_TWO).getShareKey());

            int deleted = shareLinkCommandService.deleteAllLinks();

            assertEquals(2, deleted);
            assertNull(shareLinkQueryService.getByShareKey(TEST_SHARE_KEY));
            assertNull(shareLinkQueryService.getByShareKey(TEST_SHARE_KEY_TWO));
        }

    }

    @Nested
    @DisplayName("更新分享权限")
    class UpdatePermissionTest {

        @Test
        @DisplayName("单个更新后再次查询应读到新权限")
        void updatePermission_shouldPersistAndEvictCache() {
            shareLinkMapper.insert(createShareLink(TEST_SHARE_KEY, 100));
            shareLinkQueryService.getByShareKey(TEST_SHARE_KEY);
            stubCreatorPermission(100, true);

            shareLinkCommandService.updatePermission(TEST_SHARE_KEY, new SharePermissionDTO(true, true, false, true));

            assertEquals(new SharePermissionDTO(true, true, false, true),
                    SharePermissionService.of(shareLinkQueryService.getByShareKey(TEST_SHARE_KEY)));
        }

        @Test
        @DisplayName("批量更新时任一分享超出创建者权限则整批不更新")
        void batchUpdatePermission_oneExceeds_shouldKeepAll() {
            shareLinkMapper.insert(createShareLink(TEST_SHARE_KEY, 100));
            shareLinkMapper.insert(createShareLink(TEST_SHARE_KEY_TWO, 200));
            stubCreatorPermission(100, true);
            stubCreatorPermission(200, false);

            BizException exception = assertThrows(BizException.class,
                    () -> shareLinkCommandService.batchUpdatePermission(List.of(TEST_SHARE_KEY, TEST_SHARE_KEY_TWO),
                            new SharePermissionDTO(true, true, true, true)));

            assertEquals(ErrorCode.BIZ_SHARE_PERMISSION_EXCEED.getCode(), exception.getCode());
            SharePermissionDTO browseOnly = new SharePermissionDTO(false, false, false, false);
            assertEquals(browseOnly, SharePermissionService.of(shareLinkMapper.getByShareKey(TEST_SHARE_KEY)));
            assertEquals(browseOnly, SharePermissionService.of(shareLinkMapper.getByShareKey(TEST_SHARE_KEY_TWO)));
        }

        @Test
        @DisplayName("批量更新包含不存在的分享时整批不更新")
        void batchUpdatePermission_missingShare_shouldKeepAll() {
            shareLinkMapper.insert(createShareLink(TEST_SHARE_KEY, 100));

            BizException exception = assertThrows(BizException.class,
                    () -> shareLinkCommandService.batchUpdatePermission(List.of(TEST_SHARE_KEY, TEST_SHARE_KEY_TWO),
                            new SharePermissionDTO(false, false, false, false)));

            assertEquals(ErrorCode.BIZ_SHARE_LINK_NOT_EXIST.getCode(), exception.getCode());
            verifyNoInteractions(userStorageSourceService);
        }

        @Test
        @DisplayName("批量更新成功后所有分享的缓存都读到新权限")
        void batchUpdatePermission_shouldUpdateAllAndEvictCache() {
            shareLinkMapper.insert(createShareLink(TEST_SHARE_KEY, 100));
            shareLinkMapper.insert(createShareLink(TEST_SHARE_KEY_TWO, 200));
            shareLinkQueryService.getByShareKey(TEST_SHARE_KEY);
            shareLinkQueryService.getByShareKey(TEST_SHARE_KEY_TWO);
            stubCreatorPermission(100, true);
            stubCreatorPermission(200, true);
            SharePermissionDTO permission = new SharePermissionDTO(true, true, true, false);

            int count = shareLinkCommandService.batchUpdatePermission(
                    List.of(" " + TEST_SHARE_KEY + " ", TEST_SHARE_KEY_TWO), permission);

            assertEquals(2, count);
            assertEquals(permission, SharePermissionService.of(shareLinkQueryService.getByShareKey(TEST_SHARE_KEY)));
            assertEquals(permission, SharePermissionService.of(shareLinkQueryService.getByShareKey(TEST_SHARE_KEY_TWO)));
        }

    }

    @Test
    @Transactional
    @DisplayName("演示分享按客户端限制有效数量，过期后可再创建")
    void demoShareQuotaAndExpiry() {
        DemoShareService service = new DemoShareService(shareLinkMapper, shareLinkCommandService);
        ShareLink ordinary = createShareLink("ordinary");
        ordinary.setExpireDate(new Date(0));
        shareLinkMapper.insert(ordinary);
        for (int i = 0; i < 10; i++) {
            ShareLink link = createShareLink("demo-" + i);
            link.setExpireDate(new Date(System.currentTimeMillis() + 60000));
            service.insert(link, "192.0.2.1");
        }
        ShareLink next = createShareLink("next");
        next.setExpireDate(new Date(System.currentTimeMillis() + 60000));
        assertEquals(429, assertThrows(BizException.class, () -> service.insert(next, "192.0.2.1")).getHttpStatus());
        service.insert(next, "192.0.2.2");

        ShareLink first = shareLinkMapper.getByShareKey("demo-0");
        first.setExpireDate(new Date(0));
        shareLinkMapper.updateById(first);
        ShareLink replacement = createShareLink("replacement");
        replacement.setExpireDate(new Date(System.currentTimeMillis() + 60000));
        service.insert(replacement, "192.0.2.1");
        assertNull(shareLinkMapper.getByShareKey("demo-0"));
        assertEquals(12L, shareLinkMapper.selectCount(null));
    }

    private void stubCreatorPermission(Integer userId, boolean allowAll) {
        when(storageSourceService.findIdByKey("local")).thenReturn(1);
        when(userStorageSourceService.getPermissionMapByUserIdAndStorageId(userId, 1)).thenReturn(new HashMap<>(Map.of(
                "preview", allowAll, "download", allowAll, "batchDownload", allowAll, "packageDownload", allowAll)));
    }

    private ShareLink createShareLink(String shareKey) {
        return createShareLink(shareKey, 2);
    }

    private ShareLink createShareLink(String shareKey, Integer userId) {
        ShareLink shareLink = new ShareLink();
        shareLink.setShareKey(shareKey);
        shareLink.setStorageKey("local");
        shareLink.setSharePath("/users/demo/docs/");
        shareLink.setShareItem("[]");
        shareLink.setShareType(ShareTypeEnum.FILE);
        shareLink.setUserId(userId);
        shareLink.setCreateDate(new Date());
        return shareLink;
    }

    private void clearCacheAndData() {
        for (String shareKey : List.of(TEST_SHARE_KEY, TEST_SHARE_KEY_TWO)) {
            ShareLink shareLink = shareLinkMapper.getByShareKey(shareKey);
            if (shareLink != null) {
                shareLinkMapper.deleteById(shareLink.getId());
            }
        }
        Cache cache = cacheManager.getCache("shareLink");
        if (cache != null) {
            cache.clear();
        }
    }

}