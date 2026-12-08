package im.zhaojun.zfile.module.storage.service.query;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.log.model.enums.AuditLogSceneEnum;
import im.zhaojun.zfile.module.password.model.dto.VerifyResultDTO;
import im.zhaojun.zfile.module.password.service.PasswordConfigService;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.IStorageParam;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseItemAppRequest;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseSceneResolved;
import im.zhaojun.zfile.module.storage.service.query.model.BrowseSceneTypeEnum;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link FileItemAccessService} 单元测试。
 *
 * @author zhaojun
 */
@DisplayName("FileItemAccessService 单元测试")
class FileItemAccessServiceTest {

    private final StubPasswordConfigService passwordConfigService = new StubPasswordConfigService();

    private final FileItemAccessService fileItemAccessService = new FileItemAccessService(passwordConfigService);

    @Nested
    @DisplayName("verifyParentFolderPassword")
    class VerifyParentFolderPasswordTest {

        @Test
        @DisplayName("开启父目录密码校验时应按用户根路径拼接父目录")
        void verifyParentFolderPassword_enabled_concatBasePathAndParentPath() {
            passwordConfigService.nextResult = VerifyResultDTO.success();

            BrowseSceneResolved resolved = BrowseSceneResolved.builder()
                    .sceneType(BrowseSceneTypeEnum.NORMAL)
                    .storageKey("local")
                    .storageId(1)
                    .fileService(new DummyFileService(1, "/user/"))
                    .build();
            BrowseItemAppRequest request = BrowseItemAppRequest.builder()
                    .path("/docs/a.txt")
                    .folderPassword("123456")
                    .verifyParentFolderPassword(true)
                    .build();

            assertDoesNotThrow(() -> fileItemAccessService.verifyParentFolderPassword(resolved, request));

            assertEquals(1, passwordConfigService.lastStorageId);
            assertEquals("/user/docs", passwordConfigService.lastPath);
            assertEquals("123456", passwordConfigService.lastInputPassword);
        }

        @Test
        @DisplayName("关闭父目录密码校验时应直接跳过")
        void verifyParentFolderPassword_disabled_skipVerify() {
            BrowseSceneResolved resolved = BrowseSceneResolved.builder()
                    .sceneType(BrowseSceneTypeEnum.NORMAL)
                    .storageKey("local")
                    .storageId(1)
                    .fileService(new DummyFileService(1, "/user/"))
                    .build();
            BrowseItemAppRequest request = BrowseItemAppRequest.builder()
                    .path("/docs/a.txt")
                    .verifyParentFolderPassword(false)
                    .build();

            fileItemAccessService.verifyParentFolderPassword(resolved, request);

            assertNull(passwordConfigService.lastPath);
        }

        @Test
        @DisplayName("密码校验失败时以文件名记录父目录密码失败审计并抛出原始业务异常")
        void verifyParentFolderPassword_verifyFail_throwBizException() {
            passwordConfigService.nextResult = VerifyResultDTO.fail(ErrorCode.BIZ_STORAGE_SOURCE_FOLDER_PASSWORD_REQUIRED);

            BrowseSceneResolved resolved = BrowseSceneResolved.builder()
                    .sceneType(BrowseSceneTypeEnum.NORMAL)
                    .storageKey("local")
                    .storageId(1)
                    .fileService(new DummyFileService(1, "/user/"))
                    .build();
            BrowseItemAppRequest request = BrowseItemAppRequest.builder()
                    .path("/docs/a.txt")
                    .verifyParentFolderPassword(true)
                    .build();

            BizException exception = assertThrows(BizException.class,
                    () -> fileItemAccessService.verifyParentFolderPassword(resolved, request));

            assertEquals(ErrorCode.BIZ_STORAGE_SOURCE_FOLDER_PASSWORD_REQUIRED.getCode(), exception.getCode());
            assertEquals(List.of("local", "/docs", "a.txt", BrowseSceneTypeEnum.NORMAL.name(), "a.txt"),
                    passwordConfigService.lastVerifyFailRecord);
        }

        @Test
        @DisplayName("场景为空时应使用文件项默认审计场景")
        void verifyParentFolderPassword_nullScene_shouldUseFileItemScene() {
            passwordConfigService.nextResult = VerifyResultDTO.fail(ErrorCode.BIZ_STORAGE_SOURCE_FOLDER_PASSWORD_REQUIRED);

            BrowseSceneResolved resolved = BrowseSceneResolved.builder()
                    .storageKey("local")
                    .storageId(1)
                    .fileService(new DummyFileService(1, "/user/"))
                    .build();
            BrowseItemAppRequest request = BrowseItemAppRequest.builder()
                    .path("/docs/a.txt")
                    .verifyParentFolderPassword(true)
                    .build();

            assertThrows(BizException.class,
                    () -> fileItemAccessService.verifyParentFolderPassword(resolved, request));

            assertEquals(AuditLogSceneEnum.FILE_ITEM.getValue(), passwordConfigService.lastVerifyFailRecord.get(3));
        }

    }

    private static class StubPasswordConfigService extends PasswordConfigService {

        private Integer lastStorageId;

        private String lastPath;

        private String lastInputPassword;

        private VerifyResultDTO nextResult = VerifyResultDTO.success();

        private List<String> lastVerifyFailRecord;

        @Override
        public VerifyResultDTO verifyPassword(Integer storageId, String path, String inputPassword) {
            this.lastStorageId = storageId;
            this.lastPath = path;
            this.lastInputPassword = inputPassword;
            return nextResult;
        }

        @Override
        public void recordVerifyFail(String storageKey, String path, String fileOrFolderName, String scene,
                                     String resourceName, VerifyResultDTO verifyResultDTO) {
            this.lastVerifyFailRecord = List.of(storageKey, path, fileOrFolderName, scene, resourceName);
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