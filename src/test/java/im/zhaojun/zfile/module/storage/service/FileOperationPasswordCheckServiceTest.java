package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.password.model.dto.VerifyResultDTO;
import im.zhaojun.zfile.module.password.service.PasswordConfigService;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.IStorageParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.query.StorageSourceResolver;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link FileOperationPasswordCheckService} 单元测试。
 *
 * @author zhaojun
 */
@DisplayName("FileOperationPasswordCheckService 单元测试")
class FileOperationPasswordCheckServiceTest {

    private final FileOperationPasswordCheckService fileOperationPasswordCheckService = new FileOperationPasswordCheckService();

    private final StubPasswordConfigService passwordConfigService = new StubPasswordConfigService();

    FileOperationPasswordCheckServiceTest() {
        setField(fileOperationPasswordCheckService, "passwordConfigService", passwordConfigService);
    }

    @Nested
    @DisplayName("verifyDirectoryPasswordResult")
    class VerifyDirectoryPasswordResultTest {

        @Test
        @DisplayName("应按用户根路径拼接完整目录路径")
        void verifyDirectoryPasswordResult_concatFullPath() {
            passwordConfigService.nextResult = VerifyResultDTO.success();
            DummyFileService fileService = new DummyFileService(1, "/user/");

            VerifyResultDTO result = fileOperationPasswordCheckService.verifyDirectoryPasswordResult(fileService,
                    "/docs/",
                    "123456");

            assertTrue(result.isPassed());
            assertEquals(1, passwordConfigService.lastStorageId);
            assertEquals(StringUtils.concat("/user/", "/docs/"), passwordConfigService.lastPath);
            assertEquals("123456", passwordConfigService.lastPassword);
        }

        @Test
        @DisplayName("校验失败时上层显式校验应抛出业务异常")
        void verifyDirectoryPassword_verifyFail_throwBizException() {
            passwordConfigService.nextResult = VerifyResultDTO.fail(ErrorCode.BIZ_STORAGE_SOURCE_FOLDER_PASSWORD_ERROR);
            DummyFileService fileService = new DummyFileService(2, "/user/");

            BizException exception = assertThrows(BizException.class,
                    () -> fileOperationPasswordCheckService.verifyDirectoryPassword(fileService, "/docs/", "bad"));

            assertEquals(ErrorCode.BIZ_STORAGE_SOURCE_FOLDER_PASSWORD_ERROR.getCode(), exception.getCode());
        }

    }

    @Nested
    @DisplayName("verifyBothDirectoryPasswords")
    class VerifyBothDirectoryPasswordsTest {

        @Test
        @DisplayName("应按顺序校验源目录和目标目录")
        void verifyBothDirectoryPasswords_verifySourceAndTarget() {
            DummyFileService fileService = new DummyFileService(3, "/user/");
            FileOperationPasswordCheckService fileOperationPasswordCheckService = createServiceWithResolver(fileService);

            assertDoesNotThrow(() -> fileOperationPasswordCheckService.verifyBothDirectoryPasswords("local",
                    "/source/",
                    "srcPwd",
                    "/target/",
                    "targetPwd"));

            assertEquals(2, passwordConfigService.callCount);
            assertEquals(StringUtils.concat("/user/", "/source/"), passwordConfigService.callPaths.get(0));
            assertEquals(StringUtils.concat("/user/", "/target/"), passwordConfigService.callPaths.get(1));
        }

    }

    @Nested
    @DisplayName("verifyRenameFolderPasswords")
    class VerifyRenameFolderPasswordsTest {

        @Test
        @DisplayName("重命名文件夹应按顺序校验父目录和源文件夹自身")
        void verifyRenameFolderPasswords_verifyParentAndSourceFolder() {
            DummyFileService fileService = new DummyFileService(6, "/user/");
            FileOperationPasswordCheckService fileOperationPasswordCheckService = createServiceWithResolver(fileService);

            assertDoesNotThrow(() -> fileOperationPasswordCheckService.verifyRenameFolderPasswords("local",
                    "/docs/",
                    "parentPwd",
                    "secret",
                    "sourcePwd"));

            assertEquals(2, passwordConfigService.callCount);
            assertEquals(StringUtils.concat("/user/", "/docs/"), passwordConfigService.callPaths.get(0));
            assertEquals(StringUtils.concat("/user/", "/docs/", "secret"), passwordConfigService.callPaths.get(1));
        }

    }

    @Nested
    @DisplayName("verifyDirectoryPasswordResultWithCache")
    class VerifyDirectoryPasswordResultWithCacheTest {

        @Test
        @DisplayName("同一路径首次失败后再次校验应直接命中缓存")
        void verifyDirectoryPasswordResult_withFailCache_skipSecondVerify() {
            passwordConfigService.reset();
            passwordConfigService.nextResult = VerifyResultDTO.fail(ErrorCode.BIZ_STORAGE_SOURCE_FOLDER_PASSWORD_ERROR);
            DummyFileService fileService = new DummyFileService(4, "/user/");
            Map<String, Boolean> pathCheckCache = new HashMap<>();

            VerifyResultDTO firstResult = fileOperationPasswordCheckService.verifyDirectoryPasswordResult(fileService,
                    "/docs/",
                    "bad",
                    pathCheckCache);
            VerifyResultDTO secondResult = fileOperationPasswordCheckService.verifyDirectoryPasswordResult(fileService,
                    "/docs/",
                    "bad",
                    pathCheckCache);

            assertFalse(firstResult.isPassed());
            assertFalse(secondResult.isPassed());
            assertEquals(1, passwordConfigService.callCount);
            assertEquals(Boolean.FALSE, pathCheckCache.get("/docs/"));
        }

        @Test
        @DisplayName("同一路径首次成功后再次校验应直接命中缓存")
        void verifyDirectoryPasswordResult_withSuccessCache_skipSecondVerify() {
            passwordConfigService.reset();
            passwordConfigService.nextResult = VerifyResultDTO.success();
            DummyFileService fileService = new DummyFileService(5, "/user/");
            Map<String, Boolean> pathCheckCache = new HashMap<>();

            VerifyResultDTO firstResult = fileOperationPasswordCheckService.verifyDirectoryPasswordResult(fileService,
                    "/docs/",
                    "ok",
                    pathCheckCache);
            VerifyResultDTO secondResult = fileOperationPasswordCheckService.verifyDirectoryPasswordResult(fileService,
                    "/docs/",
                    "ok",
                    pathCheckCache);

            assertTrue(firstResult.isPassed());
            assertTrue(secondResult.isPassed());
            assertEquals(1, passwordConfigService.callCount);
            assertEquals(Boolean.TRUE, pathCheckCache.get("/docs/"));
        }

    }

    private FileOperationPasswordCheckService createServiceWithResolver(AbstractBaseFileService<?> fileService) {
        FileOperationPasswordCheckService service = new FileOperationPasswordCheckService();
        setField(service, "passwordConfigService", passwordConfigService);
        setField(service, "storageSourceResolver", new StorageSourceResolver() {
            @Override
            public AbstractBaseFileService<?> getByStorageKey(String storageKey) {
                return fileService;
            }
        });
        passwordConfigService.reset();
        return service;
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

    private static class StubPasswordConfigService extends PasswordConfigService {

        private Integer lastStorageId;

        private String lastPath;

        private String lastPassword;

        private int callCount;

        private final java.util.List<String> callPaths = new java.util.ArrayList<>();

        private VerifyResultDTO nextResult = VerifyResultDTO.success();

        @Override
        public VerifyResultDTO verifyPassword(Integer storageId, String path, String inputPassword) {
            this.lastStorageId = storageId;
            this.lastPath = path;
            this.lastPassword = inputPassword;
            this.callCount++;
            this.callPaths.add(path);
            return nextResult;
        }

        void reset() {
            lastStorageId = null;
            lastPath = null;
            lastPassword = null;
            callCount = 0;
            callPaths.clear();
            nextResult = VerifyResultDTO.success();
        }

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