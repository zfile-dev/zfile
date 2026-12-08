package im.zhaojun.zfile.module.storage.service.query;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.biz.InvalidStorageSourceBizException;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.IStorageParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseItemAppRequest;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseListAppRequest;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseSceneResolved;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseSceneTypeEnum;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link BrowseSceneResolver} 单元测试。
 *
 * @author zhaojun
 */
@DisplayName("BrowseSceneResolver 单元测试")
class BrowseSceneResolverTest {

    private final StubStorageSourceResolver storageSourceResolver = new StubStorageSourceResolver();

    private final BrowseSceneResolver browseSceneResolver = new BrowseSceneResolver(storageSourceResolver);

    @Nested
    @DisplayName("resolve")
    class ResolveTest {

        @Test
        @DisplayName("普通场景存储源不存在时抛出无效存储源异常")
        void resolve_normalStorageMissing_throwInvalidStorageSource() {
            BrowseListAppRequest request = BrowseListAppRequest.builder()
                    .sceneType(BrowseSceneTypeEnum.NORMAL)
                    .storageKey("missing")
                    .build();

            assertThrows(InvalidStorageSourceBizException.class, () -> browseSceneResolver.resolve(request));
        }

        @Test
        @DisplayName("分享场景应带出分享作用域和操作者")
        void resolve_share_fillScopeAndOperatorUserId() {
            DummyFileService fileService = new DummyFileService(11);
            storageSourceResolver
                    .setFileService("share-storage", fileService);

            BrowseListAppRequest request = BrowseListAppRequest.builder()
                    .sceneType(BrowseSceneTypeEnum.SHARE)
                    .storageKey("share-storage")
                    .shareKey("share-key")
                    .shareBasePath("/share/")
                    .shareUserId(9)
                    .shareItem("[{\"name\":\"a.txt\",\"type\":\"FILE\"}]")
                    .build();

            BrowseSceneResolved result = browseSceneResolver.resolve(request);

            assertEquals(BrowseSceneTypeEnum.SHARE, result.getSceneType());
            assertEquals("share-storage", result.getStorageKey());
            assertEquals(11, result.getStorageId());
            assertEquals(9, result.getOperatorUserId());
            assertNotNull(result.getScope());
            assertEquals("share-key", result.getScope().getShareKey());
            assertEquals("/share/", result.getScope().getShareBasePath());
            assertEquals(9, result.getScope().getShareUserId());
            assertEquals(request.getShareItem(), result.getShareItem());
        }

        @Test
        @DisplayName("分享场景存储源不存在时抛出存储源不存在异常")
        void resolve_shareStorageMissing_throwStorageNotFound() {
            BrowseListAppRequest request = BrowseListAppRequest.builder()
                    .sceneType(BrowseSceneTypeEnum.SHARE)
                    .storageKey("missing")
                    .build();

            BizException exception = assertThrows(BizException.class, () -> browseSceneResolver.resolve(request));

            assertEquals(ErrorCode.BIZ_STORAGE_NOT_FOUND.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("WebDAV 场景存储源不存在时返回空服务结果")
        void resolve_webDavStorageMissing_returnEmptyResolved() {
            BrowseListAppRequest request = BrowseListAppRequest.builder()
                    .sceneType(BrowseSceneTypeEnum.WEBDAV)
                    .storageKey("missing")
                    .build();

            BrowseSceneResolved result = browseSceneResolver.resolve(request);

            assertEquals(BrowseSceneTypeEnum.WEBDAV, result.getSceneType());
            assertEquals("missing", result.getStorageKey());
            assertNull(result.getFileService());
            assertNull(result.getStorageId());
        }

        @Test
        @DisplayName("单文件普通场景应复用普通浏览解析结果")
        void resolve_itemNormal_fillStorageInfo() {
            DummyFileService fileService = new DummyFileService(12);
            storageSourceResolver
                    .setFileService("local", fileService);

            BrowseItemAppRequest request = BrowseItemAppRequest.builder()
                    .sceneType(BrowseSceneTypeEnum.NORMAL)
                    .storageKey("local")
                    .path("/docs/a.txt")
                    .build();

            BrowseSceneResolved result = browseSceneResolver.resolve(request);

            assertEquals(BrowseSceneTypeEnum.NORMAL, result.getSceneType());
            assertEquals("local", result.getStorageKey());
            assertEquals(12, result.getStorageId());
            assertSame(fileService, result.getFileService());
        }

    }

    private static class StubStorageSourceResolver extends StorageSourceResolver {

        private String storageKey;

        private AbstractBaseFileService<?> fileService;

        void setFileService(String storageKey, AbstractBaseFileService<?> fileService) {
            this.storageKey = storageKey;
            this.fileService = fileService;
        }

        @Override
        public AbstractBaseFileService<?> getByStorageKey(String storageKey) {
            if (storageKey != null && storageKey.equals(this.storageKey)) {
                return fileService;
            }
            return null;
        }

    }

    private static class DummyFileService extends AbstractBaseFileService<DummyStorageParam> {

        DummyFileService(Integer storageId) {
            this.storageId = storageId;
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