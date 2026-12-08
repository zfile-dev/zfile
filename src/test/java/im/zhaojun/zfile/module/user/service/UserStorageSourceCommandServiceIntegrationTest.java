package im.zhaojun.zfile.module.user.service;

import im.zhaojun.zfile.core.config.datasource.DataSourceBeanPostProcessor;
import im.zhaojun.zfile.core.config.mybatis.MyMetaObjectHandler;
import im.zhaojun.zfile.core.config.spring.SpringCacheConfig;
import im.zhaojun.zfile.core.config.redis.RedisRuntimeMode;
import im.zhaojun.zfile.module.storage.cache.ZFileCacheManager;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.user.mapper.UserStorageSourceMapper;
import im.zhaojun.zfile.module.user.model.entity.UserStorageSource;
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
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 按存储源新增或更新用户权限的集成测试。
 * <p>
 * 核心验证：{@link UserStorageSourceCommandService#saveByStorageId} 只作用于目标存储源，
 * 不会清掉用户在其它存储源的授权。
 * 同时验证命中更新（含 null 限速清空继承值）与未命中插入两条路径。
 *
 * @author zhaojun
 */
@SpringBootTest(
        classes = UserStorageSourceCommandServiceIntegrationTest.TestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@DisplayName("存储源视角 upsert 集成测试")
class UserStorageSourceCommandServiceIntegrationTest {

    private static final Integer USER_A = 90001;

    private static final Integer USER_B = 90002;

    private static final Integer STORAGE_A = 90011;

    private static final Integer STORAGE_B = 90012;

    @Autowired
    private UserStorageSourceCommandService userStorageSourceCommandService;

    @Autowired
    private UserStorageSourceMapper userStorageSourceMapper;

    @Autowired
    private ZFileCacheManager zfileCacheManager;

    @MockitoBean
    private AuditLogService auditLogService;

    @MockitoBean
    private RedisRuntimeMode redisRuntimeMode;

    @BeforeEach
    void setUp() {
        clearTestData();
    }

    @AfterEach
    void tearDown() {
        clearTestData();
    }

    private UserStorageSource buildRow(Integer userId, Integer storageId, String rootPath, Boolean enable,
                                       Integer downloadLimit, Integer uploadLimit, Set<String> permissions) {
        UserStorageSource row = new UserStorageSource();
        row.setUserId(userId);
        row.setStorageSourceId(storageId);
        row.setRootPath(rootPath);
        row.setEnable(enable);
        row.setProxyLimitSpeed(downloadLimit);
        row.setProxyUploadLimitSpeed(uploadLimit);
        row.setPermissions(permissions);
        return row;
    }

    @Nested
    @DisplayName("跨存储源隔离")
    class CrossStorageIsolationTest {

        @Test
        @DisplayName("保存存储源 A 的权限不应影响用户在存储源 B 的授权")
        void saveByStorageId_shouldNotTouchOtherStorage() {
            // 预置：用户 A 在 A、B 两个存储源各有一行授权
            userStorageSourceMapper.insert(
                    buildRow(USER_A, STORAGE_A, "/a", true, 1024, null, Set.of("preview", "download")));
            userStorageSourceMapper.insert(
                    buildRow(USER_A, STORAGE_B, "/b", true, 2048, 512, Set.of("preview")));

            // 仅保存存储源 A：改根目录、权限、停用、清空下载限速
            UserStorageSource updated =
                    buildRow(USER_A, STORAGE_A, "/a2", false, null, null, Set.of("preview", "download", "upload"));
            userStorageSourceCommandService.saveByStorageId(STORAGE_A, List.of(updated));

            // 存储源 A 行：被更新
            UserStorageSource rowA = userStorageSourceMapper.getByUserIdAndStorageId(USER_A, STORAGE_A);
            assertNotNull(rowA);
            assertEquals("/a2", rowA.getRootPath());
            assertFalse(rowA.getEnable());
            assertNull(rowA.getProxyLimitSpeed(), "下载限速应被清空为继承(null)");
            assertEquals(Set.of("preview", "download", "upload"), rowA.getPermissions());

            // 存储源 B 行：完全不受影响（关键隔离断言）
            UserStorageSource rowB = userStorageSourceMapper.getByUserIdAndStorageId(USER_A, STORAGE_B);
            assertNotNull(rowB, "用户在存储源 B 的授权不应被删除");
            assertEquals("/b", rowB.getRootPath());
            assertEquals(2048, rowB.getProxyLimitSpeed());
            assertEquals(512, rowB.getProxyUploadLimitSpeed());
            assertEquals(Set.of("preview"), rowB.getPermissions());
        }

    }

    @Nested
    @DisplayName("upsert 两条路径")
    class UpsertPathTest {

        @Test
        @DisplayName("命中已有行时执行更新，不新增重复行")
        void saveByStorageId_existing_shouldUpdateInPlace() {
            userStorageSourceMapper.insert(
                    buildRow(USER_A, STORAGE_A, "/a", true, null, null, Set.of("preview")));
            Integer originalId = userStorageSourceMapper.getByUserIdAndStorageId(USER_A, STORAGE_A).getId();

            userStorageSourceCommandService.saveByStorageId(STORAGE_A, List.of(
                    buildRow(USER_A, STORAGE_A, "/a", true, null, null, Set.of("preview", "download"))));

            List<UserStorageSource> rows = userStorageSourceMapper.selectByStorageId(STORAGE_A).stream()
                    .filter(r -> USER_A.equals(r.getUserId()))
                    .toList();
            assertEquals(1, rows.size(), "命中更新不应产生重复行");
            assertEquals(originalId, rows.get(0).getId());
            assertEquals(Set.of("preview", "download"), rows.get(0).getPermissions());
        }

        @Test
        @DisplayName("未命中时插入新行")
        void saveByStorageId_notExisting_shouldInsert() {
            assertNull(userStorageSourceMapper.getByUserIdAndStorageId(USER_B, STORAGE_A));

            userStorageSourceCommandService.saveByStorageId(STORAGE_A, List.of(
                    buildRow(USER_B, STORAGE_A, "/b", true, null, null, Set.of("preview"))));

            UserStorageSource inserted = userStorageSourceMapper.getByUserIdAndStorageId(USER_B, STORAGE_A);
            assertNotNull(inserted);
            assertEquals("/b", inserted.getRootPath());
            assertEquals(Set.of("preview"), inserted.getPermissions());
        }

    }

    @Nested
    @DisplayName("用户视角 diff 同步 syncByUserId")
    class SyncByUserIdTest {

        @Test
        @DisplayName("新建用户：全部行插入")
        void sync_create_shouldInsertAll() {
            userStorageSourceCommandService.syncByUserId(USER_A, List.of(
                    buildRow(USER_A, STORAGE_A, "/a", true, null, null, Set.of("preview")),
                    buildRow(USER_A, STORAGE_B, "/b", true, null, null, Set.of("preview", "download"))));

            assertEquals(2, userStorageSourceMapper.selectByUserId(USER_A).size());
        }

        @Test
        @DisplayName("编辑命中行：in-place 更新且行 id 稳定，其它行不动")
        void sync_update_shouldKeepRowId() {
            userStorageSourceMapper.insert(
                    buildRow(USER_A, STORAGE_A, "/a", true, null, null, Set.of("preview")));
            userStorageSourceMapper.insert(
                    buildRow(USER_A, STORAGE_B, "/b", true, null, null, Set.of("preview")));
            Integer idA = userStorageSourceMapper.getByUserIdAndStorageId(USER_A, STORAGE_A).getId();
            Integer idB = userStorageSourceMapper.getByUserIdAndStorageId(USER_A, STORAGE_B).getId();

            userStorageSourceCommandService.syncByUserId(USER_A, List.of(
                    buildRow(USER_A, STORAGE_A, "/a", true, null, null, Set.of("preview", "download")),
                    buildRow(USER_A, STORAGE_B, "/b", true, null, null, Set.of("preview"))));

            UserStorageSource rowA = userStorageSourceMapper.getByUserIdAndStorageId(USER_A, STORAGE_A);
            UserStorageSource rowB = userStorageSourceMapper.getByUserIdAndStorageId(USER_A, STORAGE_B);
            assertEquals(idA, rowA.getId(), "命中更新行 id 应稳定，不再抖动");
            assertEquals(idB, rowB.getId());
            assertEquals(Set.of("preview", "download"), rowA.getPermissions());
            assertEquals(Set.of("preview"), rowB.getPermissions());
        }

        @Test
        @DisplayName("请求缺失的已存在行被剪枝删除")
        void sync_absent_shouldPrune() {
            userStorageSourceMapper.insert(
                    buildRow(USER_A, STORAGE_A, "/a", true, null, null, Set.of("preview")));
            userStorageSourceMapper.insert(
                    buildRow(USER_A, STORAGE_B, "/b", true, null, null, Set.of("preview")));

            // 仅回传存储源 A
            userStorageSourceCommandService.syncByUserId(USER_A, List.of(
                    buildRow(USER_A, STORAGE_A, "/a", true, null, null, Set.of("preview"))));

            assertNotNull(userStorageSourceMapper.getByUserIdAndStorageId(USER_A, STORAGE_A));
            assertNull(userStorageSourceMapper.getByUserIdAndStorageId(USER_A, STORAGE_B),
                    "请求缺失的存储源 B 行应被剪枝");
        }

        @Test
        @DisplayName("命中更新可把代理限速清空为 null（继承）")
        void sync_update_shouldClearLimitToNull() {
            userStorageSourceMapper.insert(
                    buildRow(USER_A, STORAGE_A, "/a", true, 1024, 512, Set.of("preview")));

            userStorageSourceCommandService.syncByUserId(USER_A, List.of(
                    buildRow(USER_A, STORAGE_A, "/a", true, null, null, Set.of("preview"))));

            UserStorageSource rowA = userStorageSourceMapper.getByUserIdAndStorageId(USER_A, STORAGE_A);
            assertNull(rowA.getProxyLimitSpeed());
            assertNull(rowA.getProxyUploadLimitSpeed());
        }

        @Test
        @DisplayName("空列表清空该用户全部行")
        void sync_emptyList_shouldRemoveAll() {
            userStorageSourceMapper.insert(
                    buildRow(USER_A, STORAGE_A, "/a", true, null, null, Set.of("preview")));

            userStorageSourceCommandService.syncByUserId(USER_A, List.of());

            assertEquals(0, userStorageSourceMapper.selectByUserId(USER_A).size());
        }

    }

    @Nested
    @DisplayName("用户可用存储源缓存失效")
    class UserEnableStorageSourceCacheEvictTest {

        @Test
        @DisplayName("按存储源保存后清理所有受影响用户的可用存储源缓存")
        void saveByStorageId_shouldEvictAffectedUserCaches() {
            AtomicInteger userALoadCount = new AtomicInteger();
            AtomicInteger userBLoadCount = new AtomicInteger();
            loadUserEnableStorageSourceCache(USER_A, userALoadCount);
            loadUserEnableStorageSourceCache(USER_B, userBLoadCount);

            userStorageSourceCommandService.saveByStorageId(STORAGE_A, List.of(
                    buildRow(USER_A, STORAGE_A, "/a", true, null, null, Set.of("preview")),
                    buildRow(USER_B, STORAGE_A, "/b", false, null, null, Set.of("preview"))));

            loadUserEnableStorageSourceCache(USER_A, userALoadCount);
            loadUserEnableStorageSourceCache(USER_B, userBLoadCount);
            assertEquals(2, userALoadCount.get());
            assertEquals(2, userBLoadCount.get());
        }

        @Test
        @DisplayName("按用户同步只清理目标用户的可用存储源缓存")
        void syncByUserId_shouldEvictTargetUserCache() {
            AtomicInteger userALoadCount = new AtomicInteger();
            AtomicInteger userBLoadCount = new AtomicInteger();
            loadUserEnableStorageSourceCache(USER_A, userALoadCount);
            loadUserEnableStorageSourceCache(USER_B, userBLoadCount);

            userStorageSourceCommandService.syncByUserId(USER_A, List.of());

            loadUserEnableStorageSourceCache(USER_A, userALoadCount);
            loadUserEnableStorageSourceCache(USER_B, userBLoadCount);
            assertEquals(2, userALoadCount.get());
            assertEquals(1, userBLoadCount.get());
        }

        @Test
        @DisplayName("删除存储源权限后清理全部用户的可用存储源缓存")
        void deleteByStorageId_shouldEvictAllUserCaches() {
            AtomicInteger userALoadCount = new AtomicInteger();
            AtomicInteger userBLoadCount = new AtomicInteger();
            loadUserEnableStorageSourceCache(USER_A, userALoadCount);
            loadUserEnableStorageSourceCache(USER_B, userBLoadCount);

            userStorageSourceCommandService.deleteByStorageId(STORAGE_A);

            loadUserEnableStorageSourceCache(USER_A, userALoadCount);
            loadUserEnableStorageSourceCache(USER_B, userBLoadCount);
            assertEquals(2, userALoadCount.get());
            assertEquals(2, userBLoadCount.get());
        }

    }

    private void loadUserEnableStorageSourceCache(Integer userId, AtomicInteger loadCount) {
        zfileCacheManager.findAllEnableOrderByOrderNum(userId, ignored -> {
            loadCount.incrementAndGet();
            return List.of();
        });
    }

    private void clearTestData() {
        userStorageSourceMapper.deleteByUserId(USER_A);
        userStorageSourceMapper.deleteByUserId(USER_B);
        zfileCacheManager.clearUserEnableStorageSourceCache();
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @MapperScan("im.zhaojun.zfile.module.user.mapper")
    @Import({
            DataSourceBeanPostProcessor.class,
            MyMetaObjectHandler.class,
            SpringCacheConfig.class,
            ZFileCacheManager.class,
            UserStorageSourceCommandService.class
    })
    static class TestApplication {
    }

}