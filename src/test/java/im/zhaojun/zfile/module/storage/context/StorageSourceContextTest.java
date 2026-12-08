package im.zhaojun.zfile.module.storage.context;

import im.zhaojun.zfile.core.exception.biz.InvalidStorageSourceBizException;
import im.zhaojun.zfile.module.storage.model.bo.InitializationInfoBO;
import im.zhaojun.zfile.module.storage.model.bo.RefreshTokenCacheBO;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.dto.RefreshTokenInfoDTO;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.IStorageParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.base.RefreshTokenService;
import im.zhaojun.zfile.testutil.StorageSourceContextTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link StorageSourceContext} 单元测试。
 *
 * @author zhaojun
 */
@DisplayName("StorageSourceContext 单元测试")
class StorageSourceContextTest {

    @AfterEach
    void tearDown() {
        StorageSourceContextTestSupport.clear();
        StorageSourceContext.load(Map.of());
        InitializationInfoBO.removeInitializationInfo(1);
        RefreshTokenCacheBO.removeRefreshTokenInfo(1);
    }

    @Nested
    @DisplayName("load")
    class LoadTest {

        @Test
        @DisplayName("加载存储源类型映射后应能按类型获取原型服务")
        void load_shouldRegisterStorageTypePrototype() {
            DummyRefreshTokenFileService service = new DummyRefreshTokenFileService(1, true);

            StorageSourceContext.load(Map.of("localService", service));

            assertSame(service, StorageSourceContext.getByStorageTypeEnum(StorageTypeEnum.LOCAL));
        }

    }

    @Nested
    @DisplayName("get")
    class GetTest {

        @Test
        @DisplayName("未知 id 抛出无效存储源异常，未知 key 返回 null")
        void get_missing_shouldThrowByIdAndReturnNullByKey() {
            assertThrows(InvalidStorageSourceBizException.class, () -> StorageSourceContext.getByStorageId(404));
            assertNull(StorageSourceContext.getByStorageKey("missing"));
        }

    }

    @Nested
    @DisplayName("destroy")
    class DestroyTest {

        @Test
        @DisplayName("销毁存储源应移除上下文并清理运行时缓存")
        void destroy_shouldRemoveServiceAndCaches() {
            DummyRefreshTokenFileService service = new DummyRefreshTokenFileService(1, true);
            StorageSourceContextTestSupport.register("local", 1, service);
            InitializationInfoBO.putInitializationInfo(1, InitializationInfoBO.success());
            RefreshTokenCacheBO.putRefreshTokenInfo(1, RefreshTokenCacheBO.RefreshTokenInfo.success(new RefreshTokenInfoDTO()));

            StorageSource storageSource = new StorageSource();
            storageSource.setId(1);
            storageSource.setKey("local");

            StorageSourceContext.destroy(storageSource);

            assertTrue(service.destroyed);
            assertThrows(InvalidStorageSourceBizException.class, () -> StorageSourceContext.getByStorageId(1));
            assertNull(StorageSourceContext.getByStorageKey("local"));
            assertNull(InitializationInfoBO.getInitializationInfo(1));
            assertNull(RefreshTokenCacheBO.getRefreshTokenInfo(1));
        }

    }

    private static class DummyRefreshTokenFileService extends DummyFileService implements RefreshTokenService {

        DummyRefreshTokenFileService(Integer storageId, boolean initialized) {
            super(storageId, initialized);
        }

        @Override
        public void refreshAccessToken() {
        }

    }

    private static class DummyFileService extends AbstractBaseFileService<DummyStorageParam> {

        boolean destroyed;

        DummyFileService(Integer storageId, boolean initialized) {
            this.storageId = storageId;
            this.isInitialized = initialized;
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

        @Override
        public void destroy() {
            destroyed = true;
        }

    }

    private static class DummyStorageParam implements IStorageParam {
    }

}