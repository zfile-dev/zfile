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
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link FilePreviewPasswordCheckService} 单元测试。
 *
 * @author zhaojun
 */
@DisplayName("FilePreviewPasswordCheckService 单元测试")
class FilePreviewPasswordCheckServiceTest {

    private final StubPasswordConfigService passwordConfigService = new StubPasswordConfigService();

    @Nested
    @DisplayName("verifyPreviewFileAccess")
    class VerifyPreviewFileAccessTest {

        @Test
        @DisplayName("应按文件父目录拼接完整路径进行校验")
        void verifyPreviewFileAccess_concatParentPath() {
            DummyFileService fileService = new DummyFileService(1, "/user/");
            FilePreviewPasswordCheckService service = createServiceWithResolver(fileService);

            assertDoesNotThrow(() -> service.verifyPreviewFileAccess("local", "/docs/a.docx", "123456"));

            assertEquals(1, passwordConfigService.lastStorageId);
            assertEquals(StringUtils.concat("/user/", "/docs"), passwordConfigService.lastPath);
            assertEquals("123456", passwordConfigService.lastPassword);
        }

        @Test
        @DisplayName("密码校验失败时应抛出原始业务异常")
        void verifyPreviewFileAccess_verifyFail_throwBizException() {
            DummyFileService fileService = new DummyFileService(2, "/user/");
            FilePreviewPasswordCheckService service = createServiceWithResolver(fileService);
            passwordConfigService.nextResult = VerifyResultDTO.fail(ErrorCode.BIZ_STORAGE_SOURCE_FOLDER_PASSWORD_REQUIRED);

            BizException exception = assertThrows(BizException.class,
                    () -> service.verifyPreviewFileAccess("local", "/docs/a.docx", null));

            assertEquals(ErrorCode.BIZ_STORAGE_SOURCE_FOLDER_PASSWORD_REQUIRED.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("存储源不存在时应抛出存储源未找到异常且不校验密码")
        void verifyPreviewFileAccess_storageNotFound_throwBizException() {
            FilePreviewPasswordCheckService service = createServiceWithResolver(null);

            BizException exception = assertThrows(BizException.class,
                    () -> service.verifyPreviewFileAccess("missing", "/docs/a.docx", "123456"));

            assertEquals(ErrorCode.BIZ_STORAGE_NOT_FOUND.getCode(), exception.getCode());
            assertNull(passwordConfigService.lastStorageId);
        }

    }

    private FilePreviewPasswordCheckService createServiceWithResolver(AbstractBaseFileService<?> fileService) {
        FilePreviewPasswordCheckService service = new FilePreviewPasswordCheckService();
        ReflectionTestUtils.setField(service, "passwordConfigService", passwordConfigService);
        ReflectionTestUtils.setField(service, "storageSourceResolver", new StorageSourceResolver() {
            @Override
            public AbstractBaseFileService<?> getByStorageKey(String storageKey) {
                return fileService;
            }
        });
        passwordConfigService.reset();
        return service;
    }

    private static class StubPasswordConfigService extends PasswordConfigService {

        private Integer lastStorageId;

        private String lastPath;

        private String lastPassword;

        private VerifyResultDTO nextResult = VerifyResultDTO.success();

        @Override
        public VerifyResultDTO verifyPassword(Integer storageId, String path, String inputPassword) {
            this.lastStorageId = storageId;
            this.lastPath = path;
            this.lastPassword = inputPassword;
            return nextResult;
        }

        void reset() {
            lastStorageId = null;
            lastPath = null;
            lastPassword = null;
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