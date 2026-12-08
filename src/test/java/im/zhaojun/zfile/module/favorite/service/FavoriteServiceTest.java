package im.zhaojun.zfile.module.favorite.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.biz.FilePathSecurityBizException;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.favorite.mapper.FileFavoriteMapper;
import im.zhaojun.zfile.module.favorite.model.entity.FileFavorite;
import im.zhaojun.zfile.module.favorite.model.request.FavoriteAddRequest;
import im.zhaojun.zfile.module.favorite.model.request.FavoriteListRequest;
import im.zhaojun.zfile.module.favorite.model.request.FavoriteRemoveRequest;
import im.zhaojun.zfile.module.favorite.model.result.FavoriteResult;
import im.zhaojun.zfile.module.favorite.model.result.FavoriteStorageResult;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.user.context.UserExecutionContext;
import im.zhaojun.zfile.module.user.model.constant.UserConstant;
import im.zhaojun.zfile.module.user.model.entity.UserStorageSource;
import im.zhaojun.zfile.module.user.service.UserStorageRootPathResolver;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import im.zhaojun.zfile.testutil.StorageSourceContextTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link FavoriteService} 单元测试。当前用户经 {@link UserExecutionContext} 设置，
 * 存储源文件服务经 {@link StorageSourceContextTestSupport} 注册。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("FavoriteService 单元测试")
class FavoriteServiceTest {

    private static final String STORAGE_KEY = "local";

    private static final int STORAGE_ID = 10;

    @Mock
    private FileFavoriteMapper fileFavoriteMapper;

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private FavoriteQueryService favoriteQueryService;

    @Mock
    private FavoriteCommandService favoriteCommandService;

    @Mock
    private StorageSourceService storageSourceService;

    @Mock
    private UserStorageSourceService userStorageSourceService;

    @Mock
    private AbstractBaseFileService<?> fileService;

    private FavoriteService favoriteService;

    @BeforeEach
    void setUp() {
        favoriteService = new FavoriteService(new UserStorageRootPathResolver(), fileFavoriteMapper,
                systemConfigService, favoriteQueryService, favoriteCommandService, storageSourceService,
                userStorageSourceService);
        StorageSourceContextTestSupport.register(STORAGE_KEY, STORAGE_ID, fileService);
    }

    @AfterEach
    void tearDown() {
        StorageSourceContextTestSupport.unregister(STORAGE_KEY, STORAGE_ID);
    }

    private static <T> T asUser(Integer userId, Supplier<T> action) {
        return UserExecutionContext.runAs(userId, action);
    }

    private static void runAsUser(Integer userId, Runnable action) {
        UserExecutionContext.runAs(userId, () -> {
            action.run();
            return null;
        });
    }

    private void favoriteEnabled(boolean enabled) {
        SystemConfigDTO systemConfig = new SystemConfigDTO();
        systemConfig.setFavoriteEnabled(enabled);
        when(systemConfigService.getSystemConfig()).thenReturn(systemConfig);
    }

    private FileFavorite favorite(Integer id, Integer storageId, String fullPath, String fileName, FileTypeEnum type) {
        FileFavorite favorite = new FileFavorite();
        favorite.setId(id);
        favorite.setUserId(100);
        favorite.setStorageId(storageId);
        favorite.setFilePath(fullPath);
        favorite.setFileName(fileName);
        favorite.setFileType(type);
        return favorite;
    }

    private FileItemResult fileItem(String name, FileTypeEnum type, String path) {
        FileItemResult item = new FileItemResult();
        item.setName(name);
        item.setType(type);
        item.setPath(path);
        return item;
    }

    private StorageSource storage(Integer id, String key, String name, boolean enable) {
        StorageSource storageSource = new StorageSource();
        storageSource.setId(id);
        storageSource.setKey(key);
        storageSource.setName(name);
        storageSource.setEnable(enable);
        return storageSource;
    }

    private UserStorageSource permission(Integer storageId, String rootPath, boolean enable) {
        UserStorageSource permission = new UserStorageSource();
        permission.setUserId(100);
        permission.setStorageSourceId(storageId);
        permission.setRootPath(rootPath);
        permission.setEnable(enable);
        return permission;
    }

    @Nested
    @DisplayName("addFavorite 解析存储源并落库")
    class AddTest {

        @Test
        @DisplayName("收藏功能关闭时拒绝添加")
        void addFavorite_favoriteDisabled_throws() {
            favoriteEnabled(false);

            BizException ex = assertThrows(BizException.class,
                    () -> favoriteService.addFavorite(new FavoriteAddRequest()));

            assertEquals(ErrorCode.BIZ_FAVORITE_DISABLED.getCode(), ex.getCode());
            verify(favoriteCommandService, never()).add(any());
        }

        @Test
        @DisplayName("解析 storageKey 后按用户根路径保存存储源绝对路径")
        void add_resolvesStorageIdAndAbsolutePath() {
            favoriteEnabled(true);
            when(storageSourceService.findIdByKey("local")).thenReturn(10);
            when(userStorageSourceService.getByUserIdAndStorageId(100, 10))
                    .thenReturn(permission(10, "/team", true));
            when(favoriteCommandService.add(any(FileFavorite.class))).thenReturn(true);

            FavoriteAddRequest request = new FavoriteAddRequest();
            request.setStorageKey("local");
            request.setFullPath("/docs/a.mp4");
            request.setFileName("a.mp4");
            request.setFileType(FileTypeEnum.FILE);

            asUser(100, () -> favoriteService.addFavorite(request));

            ArgumentCaptor<FileFavorite> captor = ArgumentCaptor.forClass(FileFavorite.class);
            verify(favoriteCommandService).add(captor.capture());
            FileFavorite saved = captor.getValue();
            assertEquals(100, saved.getUserId());
            assertEquals(10, saved.getStorageId());
            assertEquals("/team/docs/a.mp4", saved.getFilePath());
            assertEquals("c7a9690f07c05d0cc6f310d12bae779f", saved.getPathHash());
            assertEquals("a.mp4", saved.getFileName());
            assertEquals(FileTypeEnum.FILE, saved.getFileType());
        }

        @Test
        @DisplayName("存储源不存在抛 BIZ_STORAGE_NOT_FOUND")
        void add_storageNotFound_throws() {
            favoriteEnabled(true);
            when(storageSourceService.findIdByKey("missing")).thenReturn(null);

            FavoriteAddRequest request = new FavoriteAddRequest();
            request.setStorageKey("missing");
            request.setFullPath("/a.mp4");
            request.setFileName("a.mp4");
            request.setFileType(FileTypeEnum.FILE);

            BizException ex = assertThrows(BizException.class,
                    () -> asUser(100, () -> favoriteService.addFavorite(request)));
            assertEquals(ErrorCode.BIZ_STORAGE_NOT_FOUND.getCode(), ex.getCode());
        }

        @Test
        @DisplayName("匿名用户拒绝并不落库")
        void add_anonymous_throwsUnauthorized() {
            favoriteEnabled(true);

            FavoriteAddRequest request = new FavoriteAddRequest();
            request.setStorageKey("local");
            request.setFullPath("/a.mp4");
            request.setFileName("a.mp4");
            request.setFileType(FileTypeEnum.FILE);

            BizException ex = assertThrows(BizException.class,
                    () -> asUser(UserConstant.ANONYMOUS_ID, () -> favoriteService.addFavorite(request)));
            assertEquals(ErrorCode.BIZ_UNAUTHORIZED.getCode(), ex.getCode());
            verify(favoriteCommandService, never()).add(any());
        }

        @Test
        @DisplayName("路径包含上级目录段时拒绝收藏")
        void add_parentPathSegment_throws() {
            favoriteEnabled(true);
            when(storageSourceService.findIdByKey("local")).thenReturn(10);

            FavoriteAddRequest request = new FavoriteAddRequest();
            request.setStorageKey("local");
            request.setFullPath("/../private/a.mp4");
            request.setFileName("a.mp4");
            request.setFileType(FileTypeEnum.FILE);

            assertThrows(FilePathSecurityBizException.class,
                    () -> asUser(100, () -> favoriteService.addFavorite(request)));
            verify(favoriteCommandService, never()).add(any());
        }

    }

    @Nested
    @DisplayName("removeFavorite 取消收藏")
    class RemoveTest {

        @Test
        @DisplayName("收藏功能关闭时拒绝取消")
        void removeFavorite_favoriteDisabled_throws() {
            favoriteEnabled(false);

            BizException ex = assertThrows(BizException.class,
                    () -> favoriteService.removeFavorite(new FavoriteRemoveRequest()));

            assertEquals(ErrorCode.BIZ_FAVORITE_DISABLED.getCode(), ex.getCode());
            verify(favoriteCommandService, never()).removeById(anyInt(), anyInt());
        }

        @Test
        @DisplayName("收藏列表按 ID 删除不可见条目")
        void remove_favoriteId_shouldDeleteWithoutResolvingStorage() {
            favoriteEnabled(true);
            when(favoriteCommandService.removeById(100, 9)).thenReturn(1);

            FavoriteRemoveRequest request = new FavoriteRemoveRequest();
            request.setFavoriteId(9);

            runAsUser(100, () -> favoriteService.removeFavorite(request));

            verify(favoriteCommandService).removeById(100, 9);
            verify(storageSourceService, never()).findIdByKey(anyString());
        }

    }

    @Nested
    @DisplayName("getFavoritePage 筛选与失效标记")
    class ListTest {

        @Test
        @DisplayName("匿名用户返回空分页, 不查库")
        void list_anonymous_returnsEmpty() {
            Page<FavoriteResult> page = asUser(UserConstant.ANONYMOUS_ID,
                    () -> favoriteService.getFavoritePage(new FavoriteListRequest()));

            assertEquals(0, page.getTotal());
            assertTrue(page.getRecords().isEmpty());
            verify(fileFavoriteMapper, never()).selectPage(any(), any());
        }

        @Test
        @DisplayName("传 storageKey 但存储源不存在时返回空分页, 不查库")
        void list_storageKeyUnresolved_returnsEmpty() {
            when(storageSourceService.findIdByKey("ghost")).thenReturn(null);

            FavoriteListRequest request = new FavoriteListRequest();
            request.setStorageKey("ghost");

            Page<FavoriteResult> page = asUser(100, () -> favoriteService.getFavoritePage(request));

            assertEquals(0, page.getTotal());
            verify(fileFavoriteMapper, never()).selectPage(any(), any());
        }

        @Test
        @DisplayName("当前页失效校验: 源文件存在标记有效, 缺失标记失效, 并回填当前存储源 key/name")
        void list_marksValidityAndFillsCurrentStorageKey() throws Exception {
            FileFavorite valid = favorite(1, 10, "/team/docs/a.mp4", "a.mp4", FileTypeEnum.FILE);
            FileFavorite invalid = favorite(2, 10, "/team/docs/b.mp4", "b.mp4", FileTypeEnum.FILE);
            Page<FileFavorite> page = new Page<>(1, 10, 2);
            page.setRecords(List.of(valid, invalid));
            when(fileFavoriteMapper.selectPage(any(), any())).thenReturn(page);

            // storageId 10 当前 key 为 renamed-local, 验证存 id 后按当前 key 回填(改名后仍解析)
            when(storageSourceService.findById(10)).thenReturn(storage(10, "renamed-local", "本地存储", true));
            when(userStorageSourceService.getByUserIdAndStorageId(100, 10))
                    .thenReturn(permission(10, "/team", true));

            when(fileService.fileListInStorageRoot("/team/docs/"))
                    .thenReturn(List.of(fileItem("a.mp4", FileTypeEnum.FILE, "/team/docs/")));

            Page<FavoriteResult> result = asUser(100,
                    () -> favoriteService.getFavoritePage(new FavoriteListRequest()));

            assertEquals(2, result.getRecords().size());
            FavoriteResult first = result.getRecords().get(0);
            assertEquals(1, first.getId());
            assertTrue(first.getValid());
            assertEquals("renamed-local", first.getStorageKey());
            assertEquals("本地存储", first.getStorageName());
            assertEquals("/docs/a.mp4", first.getFullPath());

            FavoriteResult second = result.getRecords().get(1);
            assertEquals(2, second.getId());
            assertFalse(second.getValid());
            assertEquals("/docs/b.mp4", second.getFullPath());
        }

        @Test
        @DisplayName("存储源已停用时该组条目全部标记失效")
        void list_disabledStorage_marksInvalid() {
            FileFavorite item = favorite(1, 10, "/team/docs/a.mp4", "a.mp4", FileTypeEnum.FILE);
            Page<FileFavorite> page = new Page<>(1, 10, 1);
            page.setRecords(List.of(item));
            when(fileFavoriteMapper.selectPage(any(), any())).thenReturn(page);
            when(storageSourceService.findById(10)).thenReturn(storage(10, "local", "本地", false));
            when(userStorageSourceService.getByUserIdAndStorageId(100, 10))
                    .thenReturn(permission(10, "/team", true));

            Page<FavoriteResult> result = asUser(100,
                    () -> favoriteService.getFavoritePage(new FavoriteListRequest()));

            assertFalse(result.getRecords().get(0).getValid());
            assertEquals("/docs/a.mp4", result.getRecords().get(0).getFullPath());
            verifyNoInteractions(fileService);
        }

        @Test
        @DisplayName("收藏不在当前用户根目录时标记失效且不返回绝对路径")
        void list_outsideCurrentRoot_shouldHideAbsolutePath() {
            FileFavorite item = favorite(1, 10, "/private/a.mp4", "a.mp4", FileTypeEnum.FILE);
            Page<FileFavorite> page = new Page<>(1, 10, 1);
            page.setRecords(List.of(item));
            when(fileFavoriteMapper.selectPage(any(), any())).thenReturn(page);
            when(storageSourceService.findById(10)).thenReturn(storage(10, "local", "本地", true));
            when(userStorageSourceService.getByUserIdAndStorageId(100, 10))
                    .thenReturn(permission(10, "/team", true));

            Page<FavoriteResult> result = asUser(100,
                    () -> favoriteService.getFavoritePage(new FavoriteListRequest()));

            assertFalse(result.getRecords().getFirst().getValid());
            assertNull(result.getRecords().getFirst().getFullPath());
            verifyNoInteractions(fileService);
        }

    }

    @Nested
    @DisplayName("clearInvalidFavorites")
    class ClearInvalidTest {

        @Test
        @DisplayName("仅删除失效收藏 ID")
        void clearInvalid_removesOnlyInvalidIds() throws Exception {
            FileFavorite valid = favorite(1, 10, "/team/docs/a.mp4", "a.mp4", FileTypeEnum.FILE);
            FileFavorite invalid = favorite(2, 10, "/team/docs/b.mp4", "b.mp4", FileTypeEnum.FILE);
            when(fileFavoriteMapper.selectList(any())).thenReturn(List.of(valid, invalid));
            when(storageSourceService.findById(10)).thenReturn(storage(10, "local", "本地", true));
            when(userStorageSourceService.getByUserIdAndStorageId(100, 10))
                    .thenReturn(permission(10, "/team", true));

            when(fileService.fileListInStorageRoot("/team/docs/"))
                    .thenReturn(List.of(fileItem("a.mp4", FileTypeEnum.FILE, "/team/docs/")));

            when(favoriteCommandService.removeByIds(eq(100), any())).thenReturn(1);

            int removed = asUser(100, favoriteService::clearInvalidFavorites);

            assertEquals(1, removed);
            ArgumentCaptor<List<Integer>> captor = ArgumentCaptor.forClass(List.class);
            verify(favoriteCommandService).removeByIds(eq(100), captor.capture());
            assertEquals(List.of(2), captor.getValue());
        }

        @Test
        @DisplayName("启用源列目录瞬时抛异常时不删该条目")
        void clearInvalid_listingThrows_doesNotDelete() throws Exception {
            FileFavorite item = favorite(1, 10, "/team/docs/a.mp4", "a.mp4", FileTypeEnum.FILE);
            when(fileFavoriteMapper.selectList(any())).thenReturn(List.of(item));
            when(storageSourceService.findById(10)).thenReturn(storage(10, "local", "本地", true));
            when(userStorageSourceService.getByUserIdAndStorageId(100, 10))
                    .thenReturn(permission(10, "/team", true));

            when(fileService.fileListInStorageRoot("/team/docs/"))
                    .thenThrow(new RuntimeException("network blip"));

            int removed = asUser(100, favoriteService::clearInvalidFavorites);

            assertEquals(0, removed);
            verify(favoriteCommandService, never()).removeByIds(anyInt(), any());
        }

        @Test
        @DisplayName("瞬时不可达条目不删, 但停用存储源的条目仍删")
        void clearInvalid_keepsUnverifiable_deletesDisabledStorage() throws Exception {
            FileFavorite unverifiable = favorite(1, 10, "/team/docs/a.mp4", "a.mp4", FileTypeEnum.FILE);
            FileFavorite disabledStorage = favorite(2, 20, "/x/b.mp4", "b.mp4", FileTypeEnum.FILE);
            when(fileFavoriteMapper.selectList(any())).thenReturn(List.of(unverifiable, disabledStorage));
            when(storageSourceService.findById(10)).thenReturn(storage(10, "local", "本地", true));
            when(storageSourceService.findById(20)).thenReturn(storage(20, "remote", "远端", false));
            when(userStorageSourceService.getByUserIdAndStorageId(100, 10))
                    .thenReturn(permission(10, "/team", true));
            when(userStorageSourceService.getByUserIdAndStorageId(100, 20))
                    .thenReturn(permission(20, "/", true));

            when(fileService.fileListInStorageRoot("/team/docs/"))
                    .thenThrow(new RuntimeException("network blip"));

            when(favoriteCommandService.removeByIds(eq(100), any())).thenReturn(1);

            int removed = asUser(100, favoriteService::clearInvalidFavorites);

            assertEquals(1, removed);
            ArgumentCaptor<List<Integer>> captor = ArgumentCaptor.forClass(List.class);
            verify(favoriteCommandService).removeByIds(eq(100), captor.capture());
            assertEquals(List.of(2), captor.getValue());
        }

        @Test
        @DisplayName("无收藏时返回 0, 不调用删除")
        void clearInvalid_noFavorites_returnsZero() {
            when(fileFavoriteMapper.selectList(any())).thenReturn(List.of());

            assertEquals(0, asUser(100, favoriteService::clearInvalidFavorites));
            verify(favoriteCommandService, never()).removeByIds(anyInt(), any());
        }

    }

    @Nested
    @DisplayName("getFavoriteStorages 收藏存储源统计")
    class FavoriteStoragesTest {

        @Test
        @DisplayName("没有收藏时返回空列表且不查询存储源")
        void favoriteStorages_noFavorites_returnsEmptyWithoutStorageQuery() {
            when(fileFavoriteMapper.selectStorageCountsByUserId(100)).thenReturn(List.of());

            List<FavoriteStorageResult> results = asUser(100, favoriteService::getFavoriteStorages);

            assertTrue(results.isEmpty());
            verifyNoInteractions(storageSourceService);
        }

        @Test
        @DisplayName("匿名用户不查询收藏数据")
        void favoriteStorages_anonymous_doesNotQuery() {
            List<FavoriteStorageResult> results = asUser(UserConstant.ANONYMOUS_ID,
                    favoriteService::getFavoriteStorages);

            assertTrue(results.isEmpty());
            verifyNoInteractions(fileFavoriteMapper, storageSourceService);
        }

    }

}