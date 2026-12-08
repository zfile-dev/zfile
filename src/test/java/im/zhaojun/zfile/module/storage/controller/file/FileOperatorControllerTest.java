package im.zhaojun.zfile.module.storage.controller.file;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.biz.FilePathSecurityBizException;
import im.zhaojun.zfile.core.exception.biz.StorageSourceIllegalOperationBizException;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.module.log.model.enums.AuditLogActionEnum;
import im.zhaojun.zfile.module.log.model.enums.AuditLogSceneEnum;
import im.zhaojun.zfile.module.log.service.AuditLogService;
import im.zhaojun.zfile.module.password.model.dto.VerifyResultDTO;
import im.zhaojun.zfile.module.password.service.PasswordConfigService;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceMetadata;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.model.param.IStorageParam;
import im.zhaojun.zfile.module.storage.model.param.ProxyTransferParam;
import im.zhaojun.zfile.module.storage.model.request.operator.BatchDeleteRequest;
import im.zhaojun.zfile.module.storage.model.request.operator.BatchMoveOrCopyFileRequest;
import im.zhaojun.zfile.module.storage.model.request.operator.NewFileRequest;
import im.zhaojun.zfile.module.storage.model.request.operator.NewFolderRequest;
import im.zhaojun.zfile.module.storage.model.request.operator.RenameFileRequest;
import im.zhaojun.zfile.module.storage.model.request.operator.RenameFolderRequest;
import im.zhaojun.zfile.module.storage.model.request.operator.UploadConflictCheckRequest;
import im.zhaojun.zfile.module.storage.model.request.operator.UploadFileRequest;
import im.zhaojun.zfile.module.storage.model.enums.UploadConflictStrategyEnum;
import im.zhaojun.zfile.module.storage.model.result.UploadConflictCheckResult;
import im.zhaojun.zfile.module.storage.model.result.UploadConflictDecision;
import im.zhaojun.zfile.module.storage.service.upload.UploadConflictResolveService;
import im.zhaojun.zfile.module.storage.service.upload.UploadWriteLockService;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.model.result.operator.BatchOperatorResult;
import im.zhaojun.zfile.module.storage.model.result.operator.NewFileResult;
import im.zhaojun.zfile.module.storage.service.BatchFileOperationService;
import im.zhaojun.zfile.module.storage.service.FileOperationPasswordCheckService;
import im.zhaojun.zfile.module.storage.service.FileOperationOrchestrator;
import im.zhaojun.zfile.module.storage.service.StoragePermissionService;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService;
import im.zhaojun.zfile.module.storage.service.file.NewFileTemplateService;
import im.zhaojun.zfile.module.storage.service.query.StorageSourceResolver;
import im.zhaojun.zfile.module.storage.service.upload.UploadConflictCheckService;
import im.zhaojun.zfile.module.user.service.UserStorageSourceService;
import im.zhaojun.zfile.testutil.StorageSourceContextTestSupport;
import org.springframework.core.io.Resource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.http.ResponseEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link FileOperatorController} 控制器测试。
 *
 * @author zhaojun
 */
@DisplayName("FileOperatorController 控制器测试")
class FileOperatorControllerTest {

    private final FileOperatorController controller;

    private final FileOperationPasswordCheckService fileOperationPasswordCheckService = new FileOperationPasswordCheckService();

    private final StubPasswordConfigService passwordConfigService = new StubPasswordConfigService();

    private final StubAuditLogService auditLogService = new StubAuditLogService();

    FileOperatorControllerTest() {
        UploadConflictResolveService uploadConflictResolveService = new UploadConflictResolveService();
        UploadConflictCheckService uploadConflictCheckService = new UploadConflictCheckService();
        ReflectionTestUtils.setField(uploadConflictCheckService, "fileOperationPasswordCheckService", fileOperationPasswordCheckService);
        ReflectionTestUtils.setField(uploadConflictCheckService, "uploadConflictResolveService", uploadConflictResolveService);

        BatchFileOperationService batchFileOperationService = new BatchFileOperationService();
        ReflectionTestUtils.setField(batchFileOperationService, "fileOperationPasswordCheckService", fileOperationPasswordCheckService);
        ReflectionTestUtils.setField(batchFileOperationService, "passwordConfigService", passwordConfigService);

        FileOperationOrchestrator fileOperationOrchestrator = testOrchestrator();
        ReflectionTestUtils.setField(fileOperationOrchestrator, "uploadWriteLockService", new UploadWriteLockService());
        ReflectionTestUtils.setField(fileOperationOrchestrator, "uploadConflictResolveService", uploadConflictResolveService);
        ReflectionTestUtils.setField(batchFileOperationService, "fileOperationOrchestrator", fileOperationOrchestrator);

        ReflectionTestUtils.setField(fileOperationPasswordCheckService, "passwordConfigService", passwordConfigService);
        ReflectionTestUtils.setField(fileOperationPasswordCheckService, "storageSourceResolver", new StorageSourceResolver());
        ReflectionTestUtils.setField(passwordConfigService, "auditLogService", auditLogService);
        StoragePermissionService storagePermissionService = new StoragePermissionService() {
            @Override
            public Integer check(String storageKey, FileOperatorTypeEnum action) {
                return 1;
            }
        };
        controller = new FileOperatorController(fileOperationPasswordCheckService, storagePermissionService,
                fileOperationOrchestrator, new StorageSourceResolver(), auditLogService, new NewFileTemplateService(),
                uploadConflictResolveService, uploadConflictCheckService, batchFileOperationService);
    }

    private FileOperationOrchestrator testOrchestrator() {
        return new FileOperationOrchestrator() {
            @Override
            public boolean newFolder(AbstractBaseFileService<?> fileService, String path, String name) {
                return fileService.newFolder(path, name);
            }

            @Override
            public boolean renameFile(AbstractBaseFileService<?> fileService, String path, String name, String newName) {
                return fileService.renameFile(path, name, newName);
            }

            @Override
            public boolean renameFolder(AbstractBaseFileService<?> fileService, String path, String name, String newName) {
                return fileService.renameFolder(path, name, newName);
            }

            @Override
            public String getUploadUrl(AbstractBaseFileService<?> fileService, String path, String name, Long size) {
                return fileService.getUploadUrl(path, name, size);
            }

            @Override
            public void uploadFile(AbstractProxyTransferService<?> fileService, String pathAndName,
                                   InputStream inputStream, Long size) throws Exception {
                fileService.uploadFile(pathAndName, inputStream, size);
            }

            @Override
            public boolean deleteFile(AbstractBaseFileService<?> fileService, String path, String name) {
                return fileService.deleteFile(path, name);
            }

            @Override
            public boolean deleteFolder(AbstractBaseFileService<?> fileService, String path, String name) {
                return fileService.deleteFolder(path, name);
            }

            @Override
            public boolean moveFile(AbstractBaseFileService<?> fileService, String path, String name,
                                    String targetPath, String targetName) {
                return fileService.moveFile(path, name, targetPath, targetName);
            }

            @Override
            public boolean moveFolder(AbstractBaseFileService<?> fileService, String path, String name,
                                      String targetPath, String targetName) {
                return fileService.moveFolder(path, name, targetPath, targetName);
            }

            @Override
            public boolean copyFile(AbstractBaseFileService<?> fileService, String path, String name,
                                    String targetPath, String targetName) {
                return fileService.copyFile(path, name, targetPath, targetName);
            }

            @Override
            public boolean copyFolder(AbstractBaseFileService<?> fileService, String path, String name,
                                      String targetPath, String targetName) {
                return fileService.copyFolder(path, name, targetPath, targetName);
            }
        };
    }

    @AfterEach
    void tearDown() throws Exception {
        StorageSourceContextTestSupport.clear();
        passwordConfigService.reset();
        auditLogService.reset();
    }

    @Nested
    @DisplayName("mkdir")
    class MkdirTest {

        @Test
        @DisplayName("创建成功应返回成功结果、调用显式密码校验并按接口契约传递多级名称")
        void mkdir_success_returnSuccess() throws Exception {
            DummyFileService fileService = new DummyFileService(1, "/user/");
            fileService.newFolderResult = true;
            StorageSourceContextTestSupport.register("local", 1, fileService);

            NewFolderRequest request = new NewFolderRequest();
            request.setStorageKey("local");
            request.setPath("/docs/");
            request.setName("year/2026/report");
            request.setPassword("123456");

            AjaxJson<Void> result = controller.mkdir(request);

            assertEquals(AjaxJson.CODE_SUCCESS, result.getCode());
            assertEquals("/user/docs/", passwordConfigService.lastPath);
            assertEquals("123456", passwordConfigService.lastPassword);
            assertEquals("/docs/", fileService.lastNewFolderPath);
            assertEquals("year/2026/report", fileService.lastNewFolderName);
            assertEquals(AuditLogActionEnum.FILE_MKDIR, auditLogService.lastCall().action);
            assertTrue(auditLogService.lastCall().success);
            assertEquals("FILE", auditLogService.lastCall().resourceType);
            assertEquals("year/2026/report", auditLogService.lastCall().resourceName);
            assertEquals("local", auditLogService.lastDetail().get("storageKey"));
            assertEquals("/docs/", auditLogService.lastDetail().get("path"));
            assertEquals("year/2026/report", auditLogService.lastDetail().get("name"));
        }

    }

    @Nested
    @DisplayName("mkdir 失败")
    class MkdirFailTest {

        @Test
        @DisplayName("存储源返回创建失败时抛出系统错误，只记录一次失败审计")
        void mkdir_storageReturnsFalse_throwsSystemErrorAndAuditsOnce() {
            DummyFileService fileService = new DummyFileService(1, "/user/");
            fileService.newFolderResult = false;
            StorageSourceContextTestSupport.register("local", 1, fileService);

            NewFolderRequest request = new NewFolderRequest();
            request.setStorageKey("local");
            request.setPath("/docs/");
            request.setName("report");

            BizException exception = assertThrows(BizException.class, () -> controller.mkdir(request));

            assertEquals(ErrorCode.SYSTEM_ERROR.getCode(), exception.getCode());
            assertEquals(1, auditLogService.calls.size());
            assertFalse(auditLogService.lastCall().success);
        }

    }

    @Nested
    @DisplayName("checkUploadConflicts")
    class CheckUploadConflictsTest {

        @Test
        @DisplayName("同批次同名文件(远端不存在): 仅第二个标记 batchConflict 并改写建议名")
        void checkUploadConflicts_sameBatchDuplicate_marksBatchConflictOnSecond() throws Exception {
            // fileList 返回空 => 远端不存在; 同目录两个 a.txt => reserveSuggestedName 因批次占位给第二个改名
            DummyFileService fileService = new DummyFileService(1, "/user/");
            StorageSourceContextTestSupport.register("local", 1, fileService);

            UploadConflictCheckRequest request = new UploadConflictCheckRequest();
            request.setStorageKey("local");
            request.setItems(List.of(
                    checkItem("a-1", "/docs/", "a.txt"),
                    checkItem("a-2", "/docs/", "a.txt")));

            AjaxJson<List<UploadConflictCheckResult>> result = controller.checkUploadConflicts(request);

            Map<String, UploadConflictCheckResult> byId = new HashMap<>();
            for (UploadConflictCheckResult item : result.getData()) {
                byId.put(item.getId(), item);
            }
            UploadConflictCheckResult first = byId.get("a-1");
            UploadConflictCheckResult second = byId.get("a-2");

            // 第一个: 远端不存在 + 批次内首次 => 非冲突, 建议名即原名
            assertFalse(first.isExists());
            assertFalse(first.isBatchConflict());
            assertEquals("a.txt", first.getSuggestedName());
            // 第二个: 远端不存在但批次内重名 => batchConflict=true, 建议名改写为 a(1).txt
            assertFalse(second.isExists());
            assertTrue(second.isBatchConflict());
            assertEquals("a(1).txt", second.getSuggestedName());
        }

        @Test
        @DisplayName("可自动建路径的存储源目标目录不存在时视为空目录")
        void checkUploadConflicts_folderNotExist_treatedAsEmptyNoConflict() throws Exception {
            // 写时建路径的存储源上传文件夹时子目录尚未创建, fileList 抛 BIZ_FOLDER_NOT_EXIST,
            // 应被视为空目录(无冲突)放行, 而非把整批文件标记为不可写跳过
            DummyFileService fileService = new DummyFileService(1, "/user/") {
                @Override
                public List<FileItemResult> fileList(String folderPath) {
                    throw new BizException(ErrorCode.BIZ_FOLDER_NOT_EXIST);
                }

                @Override
                public StorageSourceMetadata getStorageSourceMetadata() {
                    StorageSourceMetadata metadata = new StorageSourceMetadata();
                    metadata.setNeedCreateFolderBeforeUpload(false);
                    return metadata;
                }
            };
            StorageSourceContextTestSupport.register("local", 1, fileService);

            UploadConflictCheckRequest request = new UploadConflictCheckRequest();
            request.setStorageKey("local");
            request.setItems(List.of(
                    checkItem("c-1", "/newdir/", "config.toml"),
                    checkItem("c-2", "/newdir/", "compose.yml")));

            AjaxJson<List<UploadConflictCheckResult>> result = controller.checkUploadConflicts(request);

            Map<String, UploadConflictCheckResult> byId = new HashMap<>();
            for (UploadConflictCheckResult item : result.getData()) {
                byId.put(item.getId(), item);
            }
            UploadConflictCheckResult first = byId.get("c-1");
            UploadConflictCheckResult second = byId.get("c-2");

            // 目录不存在 => 无冲突放行: 可写、远端不存在、建议名即原名(而非 failed)
            assertTrue(first.isWritable());
            assertFalse(first.isExists());
            assertEquals("config.toml", first.getSuggestedName());
            assertTrue(second.isWritable());
            assertFalse(second.isExists());
            assertEquals("compose.yml", second.getSuggestedName());
        }

        @Test
        @DisplayName("需预建目录的存储源目标目录不存在时标记为不可写")
        void checkUploadConflicts_folderMustExist_marksUnwritable() throws Exception {
            DummyFileService fileService = new DummyFileService(1, "/user/") {
                @Override
                public List<FileItemResult> fileList(String folderPath) {
                    throw new BizException(ErrorCode.BIZ_FOLDER_NOT_EXIST);
                }
            };
            StorageSourceContextTestSupport.register("onedrive", 1, fileService);

            UploadConflictCheckRequest request = new UploadConflictCheckRequest();
            request.setStorageKey("onedrive");
            request.setItems(List.of(checkItem("d-1", "/newdir/", "config.toml")));

            UploadConflictCheckResult result = controller.checkUploadConflicts(request).getData().getFirst();

            assertFalse(result.isWritable());
            assertEquals(ErrorCode.BIZ_FOLDER_NOT_EXIST.getCode(), result.getErrorCode());
            assertEquals(ErrorCode.BIZ_FOLDER_NOT_EXIST.getMessage(), result.getMessage());
        }

        private UploadConflictCheckRequest.Item checkItem(String id, String path, String name) {
            UploadConflictCheckRequest.Item item = new UploadConflictCheckRequest.Item();
            item.setId(id);
            item.setPath(path);
            item.setName(name);
            return item;
        }

    }

    @Nested
    @DisplayName("deleteFile")
    class DeleteFileTest {

        @Test
        @DisplayName("同一路径密码失败后应命中缓存并直接返回失败")
        void deleteFile_samePathPasswordFail_useCache() throws Exception {
            DummyFileService fileService = new DummyFileService(2, "/user/");
            StorageSourceContextTestSupport.register("local", 2, fileService);
            passwordConfigService.nextResult = VerifyResultDTO.fail(ErrorCode.BIZ_STORAGE_SOURCE_FOLDER_PASSWORD_ERROR);

            BatchDeleteRequest request = new BatchDeleteRequest();
            request.setStorageKey("local");
            request.setDeleteItems(List.of(
                    createDeleteItem("/docs/", "a.txt", FileTypeEnum.FILE, "bad"),
                    createDeleteItem("/docs/", "b.txt", FileTypeEnum.FILE, "bad")
            ));

            AjaxJson<List<BatchOperatorResult>> result = controller.deleteFile(request);

            assertEquals(AjaxJson.CODE_SUCCESS, result.getCode());
            assertEquals(2, result.getData().size());
            assertFalse(result.getData().get(0).isSuccess());
            assertFalse(result.getData().get(1).isSuccess());
            assertEquals("密码错误", result.getData().get(0).getMessage());
            assertEquals(1, passwordConfigService.callCount);
            assertNull(fileService.lastDeleteFileName);
            assertEquals(AuditLogActionEnum.FILE_DELETE, auditLogService.lastCall().action);
            assertFalse(auditLogService.lastCall().success);
            assertEquals("delete", auditLogService.lastDetail().get("action"));
            assertEquals(0, auditLogService.lastDetail().get("successCount"));
            assertEquals(2, auditLogService.lastDetail().get("failCount"));
            assertEquals(2, ((List<?>) auditLogService.lastDetail().get("items")).size());
            assertEquals("a.txt 等 2 项", auditLogService.lastCall().resourceName);
            assertEquals("批量删除文件 2 项", auditLogService.lastCall().summary);
        }

        @Test
        @DisplayName("删除受保护文件夹时应校验文件夹自身密码")
        void deleteFile_folderSourcePasswordFail_skipDeleteFolder() throws Exception {
            DummyFileService fileService = new DummyFileService(2, "/user/");
            StorageSourceContextTestSupport.register("local", 2, fileService);
            passwordConfigService.resultByPath.put("/user/docs/secret",
                    VerifyResultDTO.fail(ErrorCode.BIZ_STORAGE_SOURCE_FOLDER_PASSWORD_REQUIRED));

            BatchDeleteRequest request = new BatchDeleteRequest();
            request.setStorageKey("local");
            request.setDeleteItems(List.of(
                    createDeleteItem("/docs/", "secret", FileTypeEnum.FOLDER, "")
            ));

            AjaxJson<List<BatchOperatorResult>> result = controller.deleteFile(request);

            assertEquals(AjaxJson.CODE_SUCCESS, result.getCode());
            assertEquals(2, passwordConfigService.callCount);
            assertFalse(result.getData().get(0).isSuccess());
            assertEquals(ErrorCode.BIZ_STORAGE_SOURCE_FOLDER_PASSWORD_REQUIRED.getCode(), result.getData().get(0).getCode());
            assertEquals("/docs/secret", result.getData().get(0).getPasswordPath());
            assertNull(fileService.lastDeleteFolderName);
        }

    }

    @Nested
    @DisplayName("renameFolder")
    class RenameFolderTest {

        @Test
        @DisplayName("重命名文件夹时应校验父目录和源文件夹自身密码")
        void renameFolder_success_verifyParentAndSourceFolder() throws Exception {
            DummyFileService fileService = new DummyFileService(3, "/user/");
            fileService.renameFolderResult = true;
            StorageSourceContextTestSupport.register("local", 3, fileService);

            RenameFolderRequest request = new RenameFolderRequest();
            request.setStorageKey("local");
            request.setPath("/docs/");
            request.setName("secret");
            request.setNewName("public");
            request.setParentPathPassword("parentPwd");
            request.setSourceFolderPassword("sourcePwd");

            AjaxJson<Void> result = controller.renameFolder(request);

            assertEquals(AjaxJson.CODE_SUCCESS, result.getCode());
            assertEquals(List.of("/user/docs/", "/user/docs/secret"), passwordConfigService.callPaths);
            assertEquals("/docs/", fileService.lastRenameFolderPath);
            assertEquals("secret", fileService.lastRenameFolderName);
            assertEquals("public", fileService.lastRenameFolderNewName);
            assertEquals(AuditLogActionEnum.FILE_RENAME, auditLogService.lastCall().action);
            assertTrue(auditLogService.lastCall().success);
            assertEquals("folder", auditLogService.lastDetail().get("type"));
            assertEquals("public", auditLogService.lastDetail().get("targetName"));
        }

    }

    @Nested
    @DisplayName("getUploadFileUrl")
    class GetUploadFileUrlTest {

        @Test
        @DisplayName("获取上传地址成功时审计详情不应包含完整 uploadUrl")
        void getUploadFileUrl_success_auditShouldNotContainUploadUrl() throws Exception {
            DummyFileService fileService = new DummyFileService(5, "/user/");
            fileService.uploadUrl = "https://upload.example.com/token-secret";
            StorageSourceContextTestSupport.register("local", 5, fileService);

            UploadFileRequest request = new UploadFileRequest();
            request.setStorageKey("local");
            request.setPath("/docs/");
            request.setName("report.pdf");
            request.setSize(1024L);
            request.setPassword("123456");

            AjaxJson<String> result = controller.getUploadFileUrl(request);

            assertEquals(AjaxJson.CODE_SUCCESS, result.getCode());
            assertEquals("https://upload.example.com/token-secret", result.getData());
            assertEquals(AuditLogActionEnum.FILE_UPLOAD, auditLogService.lastCall().action);
            assertTrue(auditLogService.lastCall().success);
            assertEquals("report.pdf", auditLogService.lastDetail().get("name"));
            assertEquals(1024L, auditLogService.lastDetail().get("size"));
            assertFalse(auditLogService.lastDetail().containsKey("uploadUrl"));
            assertFalse(auditLogService.lastDetail().containsValue("https://upload.example.com/token-secret"));
        }

        @Test
        @DisplayName("获取上传地址失败时审计消息应脱敏 URL 和 token")
        void getUploadFileUrl_fail_auditMessageShouldSanitizeUrlAndToken() throws Exception {
            DummyFileService fileService = new DummyFileService(5, "/user/");
            fileService.uploadException = new RuntimeException(
                    "上传失败: https://upload.example.com/file?token=raw-token&Signature=secret");
            StorageSourceContextTestSupport.register("local", 5, fileService);

            UploadFileRequest request = new UploadFileRequest();
            request.setStorageKey("local");
            request.setPath("/docs/");
            request.setName("report.pdf");
            request.setSize(1024L);

            assertThrows(RuntimeException.class, () -> controller.getUploadFileUrl(request));

            assertEquals(AuditLogActionEnum.FILE_UPLOAD, auditLogService.lastCall().action);
            assertFalse(auditLogService.lastCall().success);
            String message = (String) auditLogService.lastDetail().get("message");
            assertTrue(message.contains("[URL]"));
            assertFalse(message.contains("https://upload.example.com"));
            assertFalse(message.contains("raw-token"));
            assertFalse(message.contains("Signature=secret"));
        }

        @Test
        @DisplayName("上传目录密码错误时应记录文件夹密码失败审计且不包含明文密码")
        void getUploadFileUrl_wrongFolderPassword_shouldRecordPasswordFailAudit() throws Exception {
            DummyFileService fileService = new DummyFileService(5, "/user/");
            StorageSourceContextTestSupport.register("local", 5, fileService);
            passwordConfigService.nextResult = VerifyResultDTO.fail(ErrorCode.BIZ_STORAGE_SOURCE_FOLDER_PASSWORD_ERROR);

            UploadFileRequest request = new UploadFileRequest();
            request.setStorageKey("local");
            request.setPath("/docs/");
            request.setName("report.pdf");
            request.setSize(1024L);
            request.setPassword("plain-password");

            assertThrows(BizException.class, () -> controller.getUploadFileUrl(request));

            assertEquals(AuditLogActionEnum.FILE_UPLOAD, auditLogService.lastCall().action);
            assertFalse(auditLogService.lastCall().success);
            assertEquals(AuditLogActionEnum.FILE_PASSWORD_VERIFY_FAIL, auditLogService.calls.get(0).action);
            Map<String, Object> detail = auditLogService.detailAt(0);
            assertEquals("local", detail.get("storageKey"));
            assertEquals("/docs/", detail.get("path"));
            assertEquals(AuditLogSceneEnum.FILE_OPERATION.getValue(), detail.get("scene"));
            assertFalse(detail.toString().contains("plain-password"));
        }

    }

    @Nested
    @DisplayName("moveFile")
    class MoveFileTest {

        @Test
        @DisplayName("移动文件时应先校验源目录和目标目录密码")
        void moveFile_success_verifyBothDirectories() throws Exception {
            DummyFileService fileService = new DummyFileService(3, "/user/");
            fileService.moveFileResult = true;
            StorageSourceContextTestSupport.register("local", 3, fileService);

            BatchMoveOrCopyFileRequest request = new BatchMoveOrCopyFileRequest();
            request.setStorageKey("local");
            request.setPath("/source/");
            request.setNameList(List.of("a.txt"));
            request.setTargetPath("/target/");
            request.setTargetNameList(List.of("a.txt"));
            request.setSrcPathPassword("srcPwd");
            request.setTargetPathPassword("targetPwd");

            AjaxJson<List<BatchOperatorResult>> result = controller.moveFile(request, "move", "file");

            assertEquals(AjaxJson.CODE_SUCCESS, result.getCode());
            assertEquals(2, passwordConfigService.callCount);
            assertEquals(List.of("/user/source/", "/user/target/"), passwordConfigService.callPaths);
            assertEquals("/source/", fileService.lastMoveSourcePath);
            assertEquals("a.txt", fileService.lastMoveSourceName);
            assertEquals("/target/", fileService.lastMoveTargetPath);
            assertEquals("a.txt", fileService.lastMoveTargetName);
            assertTrue(result.getData().get(0).isSuccess());
            assertEquals(AuditLogActionEnum.FILE_MOVE, auditLogService.lastCall().action);
            assertTrue(auditLogService.lastCall().success);
            assertEquals("move", auditLogService.lastDetail().get("action"));
            assertEquals("file", auditLogService.lastDetail().get("type"));
            assertEquals(1, auditLogService.lastDetail().get("successCount"));
            assertEquals("a.txt", auditLogService.lastCall().resourceName);
            assertEquals("批量移动文件 1 项", auditLogService.lastCall().summary);
        }

        @Test
        @DisplayName("移动文件夹时应校验源文件夹自身密码")
        void moveFolder_success_verifySourceFolder() throws Exception {
            DummyFileService fileService = new DummyFileService(4, "/user/");
            fileService.moveFolderResult = true;
            StorageSourceContextTestSupport.register("local", 4, fileService);

            BatchMoveOrCopyFileRequest request = new BatchMoveOrCopyFileRequest();
            request.setStorageKey("local");
            request.setPath("/source/");
            request.setNameList(List.of("secret"));
            request.setTargetPath("/target/");
            request.setTargetNameList(List.of("secret"));
            request.setSrcPathPassword("srcPwd");
            request.setTargetPathPassword("targetPwd");
            request.setSourceFolderPasswordList(List.of("folderPwd"));

            AjaxJson<List<BatchOperatorResult>> result = controller.moveFile(request, "move", "folder");

            assertEquals(AjaxJson.CODE_SUCCESS, result.getCode());
            assertEquals(3, passwordConfigService.callCount);
            assertEquals(List.of("/user/source/", "/user/target/", "/user/source/secret"), passwordConfigService.callPaths);
            assertEquals("/source/", fileService.lastMoveSourcePath);
            assertEquals("secret", fileService.lastMoveSourceName);
            assertTrue(result.getData().get(0).isSuccess());
        }

        @Test
        @DisplayName("移动 PDF 文件夹到同级 PDF123 文件夹不应误判为子文件夹")
        void moveFolder_toSiblingWithSamePrefix() throws Exception {
            DummyFileService fileService = new DummyFileService(4, "/user/");
            fileService.moveFolderResult = true;
            StorageSourceContextTestSupport.register("local", 4, fileService);

            BatchMoveOrCopyFileRequest request = createMoveOrCopyFolderRequest();
            request.setPath("/");
            request.setNameList(List.of("PDF"));
            request.setTargetPath("/PDF123/");
            request.setTargetNameList(List.of("PDF"));

            AjaxJson<List<BatchOperatorResult>> result = controller.moveFile(request, "move", "folder");

            assertEquals(AjaxJson.CODE_SUCCESS, result.getCode());
            assertTrue(result.getData().get(0).isSuccess());
            assertEquals("/PDF123/", fileService.lastMoveTargetPath);
        }

        @Test
        @DisplayName("移动 PDF 文件夹到自身或子文件夹仍应拦截")
        void moveFolder_toItselfOrChild() throws Exception {
            DummyFileService fileService = new DummyFileService(4, "/user/");
            StorageSourceContextTestSupport.register("local", 4, fileService);

            BatchMoveOrCopyFileRequest request = createMoveOrCopyFolderRequest();
            request.setPath("/");
            request.setNameList(List.of("PDF"));
            request.setTargetNameList(List.of("PDF"));

            for (String targetPath : List.of("/PDF", "/PDF/", "/PDF/child/")) {
                request.setTargetPath(targetPath);

                AjaxJson<List<BatchOperatorResult>> result = controller.moveFile(request, "move", "folder");

                assertEquals(AjaxJson.CODE_SUCCESS, result.getCode());
                assertFalse(result.getData().get(0).isSuccess());
                assertEquals("不能移动文件夹到自己的子文件夹下", result.getData().get(0).getMessage());
                assertNull(fileService.lastMoveSourcePath);
            }
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({"move, MOVE_SOURCE_FOLDER", "copy, COPY_SOURCE_FOLDER"})
        @DisplayName("文件夹源密码失败时应记录对应的源文件夹场景")
        void moveOrCopyFolder_sourcePasswordFail_recordSourceFolderScene(String action,
                                                                         AuditLogSceneEnum expectedScene) throws Exception {
            DummyFileService fileService = new DummyFileService(4, "/user/");
            StorageSourceContextTestSupport.register("local", 4, fileService);
            passwordConfigService.resultByPath.put("/user/source/secret",
                    VerifyResultDTO.fail(ErrorCode.BIZ_STORAGE_SOURCE_FOLDER_PASSWORD_ERROR));

            BatchMoveOrCopyFileRequest request = createMoveOrCopyFolderRequest();

            AjaxJson<List<BatchOperatorResult>> result = controller.moveFile(request, action, "folder");

            assertEquals(AjaxJson.CODE_SUCCESS, result.getCode());
            assertFalse(result.getData().get(0).isSuccess());
            assertEquals(AuditLogActionEnum.FILE_PASSWORD_VERIFY_FAIL, auditLogService.calls.get(0).action);
            Map<String, Object> detail = auditLogService.detailAt(0);
            assertEquals("/source/secret", detail.get("path"));
            assertEquals(expectedScene.getValue(), detail.get("scene"));
        }

        @Test
        @DisplayName("非法 action 不应默认记录为移动场景")
        void moveFile_invalidAction_shouldReject() throws Exception {
            DummyFileService fileService = new DummyFileService(4, "/user/");
            StorageSourceContextTestSupport.register("local", 4, fileService);

            BatchMoveOrCopyFileRequest request = createMoveOrCopyFolderRequest();

            BizException exception = assertThrows(BizException.class,
                    () -> controller.moveFile(request, "rename", "folder"));

            assertEquals(ErrorCode.BIZ_BAD_REQUEST.getCode(), exception.getCode());
            assertTrue(auditLogService.calls.isEmpty());
        }

    }

    @Nested
    @DisplayName("newFile")
    class NewFileTest {

        @Test
        @DisplayName("新建 JSON 文件成功应写入模板内容并记录审计")
        void newFile_jsonSuccess_uploadAndAudit() throws Exception {
            DummyProxyFileService fileService = new DummyProxyFileService(6, "/user/");
            StorageSourceContextTestSupport.register("local", 6, fileService);

            NewFileRequest request = createNewFileRequest("local", "/docs/", "data", "json");

            AjaxJson<NewFileResult> result = controller.newFile(request);

            assertEquals(AjaxJson.CODE_SUCCESS, result.getCode());
            NewFileResult data = result.getData();
            assertEquals("data.json", data.getName());
            assertEquals("/docs/", data.getPath());
            assertEquals("/docs/data.json", data.getFullPath());
            assertEquals(3L, data.getSize());
            assertNotNull(data.getTime());

            assertEquals("/docs/data.json", fileService.lastUploadPathAndName);
            assertEquals(3L, fileService.lastUploadSize);
            assertEquals("{}\n", new String(fileService.lastUploadBytes, StandardCharsets.UTF_8));

            assertEquals(AuditLogActionEnum.FILE_NEW_FILE, auditLogService.lastCall().action);
            assertTrue(auditLogService.lastCall().success);
            assertEquals("data.json", auditLogService.lastCall().resourceName);
            assertEquals("local", auditLogService.lastDetail().get("storageKey"));
            assertEquals("/docs/", auditLogService.lastDetail().get("path"));
            assertEquals("data.json", auditLogService.lastDetail().get("name"));
            assertEquals("json", auditLogService.lastDetail().get("templateType"));
        }

        @Test
        @DisplayName("目标文件已存在时应拒绝且不写入")
        void newFile_fileAlreadyExists_throwAndNoUpload() throws Exception {
            DummyProxyFileService fileService = new DummyProxyFileService(6, "/user/");
            fileService.fileItemResult = new FileItemResult();
            StorageSourceContextTestSupport.register("local", 6, fileService);

            NewFileRequest request = createNewFileRequest("local", "/docs/", "data", "json");

            BizException exception = assertThrows(BizException.class, () -> controller.newFile(request));

            assertEquals(ErrorCode.BIZ_FILE_ALREADY_EXIST.getCode(), exception.getCode());
            assertNull(fileService.lastUploadPathAndName);
            assertEquals(AuditLogActionEnum.FILE_NEW_FILE, auditLogService.lastCall().action);
            assertFalse(auditLogService.lastCall().success);
        }

        @Test
        @DisplayName("请求路径包含路径穿越时应拒绝且不写入")
        void newFile_pathTraversal_rejected() throws Exception {
            DummyProxyFileService fileService = new DummyProxyFileService(6, "/user/");
            StorageSourceContextTestSupport.register("local", 6, fileService);

            NewFileRequest request = createNewFileRequest("local", "/docs/../secret/", "data", "json");

            FilePathSecurityBizException exception = assertThrows(FilePathSecurityBizException.class,
                    () -> controller.newFile(request));

            assertEquals(ErrorCode.BIZ_FILE_PATH_ILLEGAL.getCode(), exception.getCode());
            assertNull(fileService.lastUploadPathAndName);
            assertEquals(AuditLogActionEnum.FILE_NEW_FILE, auditLogService.lastCall().action);
            assertFalse(auditLogService.lastCall().success);
        }

        @Test
        @DisplayName("不支持的模板类型应拒绝且不写入")
        void newFile_unsupportedTemplateType_rejected() throws Exception {
            DummyProxyFileService fileService = new DummyProxyFileService(6, "/user/");
            StorageSourceContextTestSupport.register("local", 6, fileService);

            NewFileRequest request = createNewFileRequest("local", "/docs/", "data", "exe");

            BizException exception = assertThrows(BizException.class, () -> controller.newFile(request));

            assertEquals(ErrorCode.BIZ_UNSUPPORTED_OPERATION_TYPE.getCode(), exception.getCode());
            assertNull(fileService.lastUploadPathAndName);
            assertEquals(AuditLogActionEnum.FILE_NEW_FILE, auditLogService.lastCall().action);
            assertFalse(auditLogService.lastCall().success);
        }

    }

    @Nested
    @DisplayName("uploadEmptyFile")
    class UploadEmptyFileTest {

        @Test
        @DisplayName("代理类存储上传空文件应以 0 字节调用 uploadFile 并记录审计")
        void uploadEmptyFile_proxyStorage_uploadZeroByteAndAudit() throws Exception {
            DummyProxyFileService fileService = new DummyProxyFileService(7, "/user/");
            StorageSourceContextTestSupport.register("local", 7, fileService);

            UploadFileRequest request = new UploadFileRequest();
            request.setStorageKey("local");
            request.setPath("/docs/");
            request.setName("empty.bin");

            AjaxJson<?> result = controller.uploadEmptyFile(request);

            assertEquals(AjaxJson.CODE_SUCCESS, result.getCode());
            assertEquals("/docs/empty.bin", fileService.lastUploadPathAndName);
            assertEquals(0L, fileService.lastUploadSize);
            assertEquals(0, fileService.lastUploadBytes.length);
            assertEquals(AuditLogActionEnum.FILE_UPLOAD, auditLogService.lastCall().action);
            assertTrue(auditLogService.lastCall().success);
            assertEquals("empty.bin", auditLogService.lastCall().resourceName);
            assertEquals("local", auditLogService.lastDetail().get("storageKey"));
            assertEquals("/docs/", auditLogService.lastDetail().get("path"));
            assertEquals("empty.bin", auditLogService.lastDetail().get("name"));
            assertEquals(0, auditLogService.lastDetail().get("size"));
        }

        @Test
        @DisplayName("非代理类存储应拒绝且记录失败审计")
        void uploadEmptyFile_nonProxyStorage_rejected() throws Exception {
            DummyFileService fileService = new DummyFileService(8, "/user/");
            StorageSourceContextTestSupport.register("local", 8, fileService);

            UploadFileRequest request = new UploadFileRequest();
            request.setStorageKey("local");
            request.setPath("/docs/");
            request.setName("empty.bin");

            BizException exception = assertThrows(BizException.class,
                    () -> controller.uploadEmptyFile(request));

            assertEquals(ErrorCode.BIZ_STORAGE_NOT_SUPPORT_OPERATION.getCode(), exception.getCode());
            assertEquals(AuditLogActionEnum.FILE_UPLOAD, auditLogService.lastCall().action);
            assertFalse(auditLogService.lastCall().success);
        }

        @Test
        @DisplayName("请求路径包含路径穿越时应拒绝且不写入")
        void uploadEmptyFile_pathTraversal_rejected() throws Exception {
            DummyProxyFileService fileService = new DummyProxyFileService(7, "/user/");
            StorageSourceContextTestSupport.register("local", 7, fileService);

            UploadFileRequest request = new UploadFileRequest();
            request.setStorageKey("local");
            request.setPath("/docs/../secret/");
            request.setName("empty.bin");

            FilePathSecurityBizException exception = assertThrows(FilePathSecurityBizException.class,
                    () -> controller.uploadEmptyFile(request));

            assertEquals(ErrorCode.BIZ_FILE_PATH_ILLEGAL.getCode(), exception.getCode());
            assertNull(fileService.lastUploadPathAndName);
            assertEquals(AuditLogActionEnum.FILE_UPLOAD, auditLogService.lastCall().action);
            assertFalse(auditLogService.lastCall().success);
        }

        @Test
        @DisplayName("跳过策略命中已存在目标时返回 skipped 并以原文件名记录跳过审计")
        void uploadEmptyFile_skipStrategy_targetExists_auditSkipped() throws Exception {
            DummyProxyFileService fileService = new DummyProxyFileService(7, "/user/");
            fileService.registerExisting("/docs/empty.bin");
            StorageSourceContextTestSupport.register("local", 7, fileService);

            UploadFileRequest request = new UploadFileRequest();
            request.setStorageKey("local");
            request.setPath("/docs/");
            request.setName("empty.bin");
            request.setConflictStrategy(UploadConflictStrategyEnum.SKIP);

            AjaxJson<UploadConflictDecision> result = controller.uploadEmptyFile(request);

            assertEquals(AjaxJson.CODE_SUCCESS, result.getCode());
            assertTrue(result.getData().isSkipped());
            assertTrue(auditLogService.lastCall().success);
            assertEquals("上传空文件跳过", auditLogService.lastCall().summary);
            assertEquals("empty.bin", auditLogService.lastCall().resourceName);
        }

        @Test
        @DisplayName("重命名策略命中已存在目标时返回并审计最终文件名")
        void uploadEmptyFile_renameStrategy_targetExists_auditFinalName() throws Exception {
            DummyProxyFileService fileService = new DummyProxyFileService(7, "/user/");
            fileService.registerExisting("/docs/empty.bin");
            StorageSourceContextTestSupport.register("local", 7, fileService);

            UploadFileRequest request = new UploadFileRequest();
            request.setStorageKey("local");
            request.setPath("/docs/");
            request.setName("empty.bin");
            request.setConflictStrategy(UploadConflictStrategyEnum.RENAME);

            AjaxJson<UploadConflictDecision> result = controller.uploadEmptyFile(request);

            assertEquals(AjaxJson.CODE_SUCCESS, result.getCode());
            assertEquals("empty(1).bin", result.getData().getName());
            assertEquals("上传空文件成功", auditLogService.lastCall().summary);
            assertEquals("empty(1).bin", auditLogService.lastCall().resourceName);
        }

        @Test
        @DisplayName("FAIL_ON_EXIST 命中已存在目标时抛文件已存在异常并记录失败审计")
        void uploadEmptyFile_failOnExist_targetExists_throws() throws Exception {
            DummyProxyFileService fileService = new DummyProxyFileService(7, "/user/");
            fileService.registerExisting("/docs/empty.bin");
            StorageSourceContextTestSupport.register("local", 7, fileService);

            UploadFileRequest request = new UploadFileRequest();
            request.setStorageKey("local");
            request.setPath("/docs/");
            request.setName("empty.bin");
            request.setConflictStrategy(UploadConflictStrategyEnum.FAIL_ON_EXIST);

            BizException exception = assertThrows(BizException.class,
                    () -> controller.uploadEmptyFile(request));

            assertEquals(ErrorCode.BIZ_FILE_ALREADY_EXIST.getCode(), exception.getCode());
            assertFalse(auditLogService.lastCall().success);
            assertEquals("上传空文件失败", auditLogService.lastCall().summary);
        }

    }

    @Nested
    @DisplayName("缺少操作权限")
    class PermissionDeniedTest {

        private final FileOperatorController deniedController;

        PermissionDeniedTest() {
            StoragePermissionService permissionService = new StoragePermissionService();
            ReflectionTestUtils.setField(permissionService, "storageSourceService", new StorageSourceService() {
                @Override
                public Integer findIdByKey(String storageKey) {
                    return 7;
                }
            });
            ReflectionTestUtils.setField(permissionService, "userStorageSourceService", new UserStorageSourceService() {
                @Override
                public boolean checkCurrentUserPermission(Integer storageId, FileOperatorTypeEnum operatorTypeEnum) {
                    return false;
                }
            });
            FileOperationOrchestrator orchestrator = new FileOperationOrchestrator();
            ReflectionTestUtils.setField(orchestrator, "storagePermissionService", permissionService);
            deniedController = new FileOperatorController(fileOperationPasswordCheckService, permissionService,
                    orchestrator, new StorageSourceResolver(), auditLogService, null, null, null, null);
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({
                "mkdir, NEW_FOLDER, FILE_MKDIR",
                "renameFile, RENAME, FILE_RENAME",
                "renameFolder, RENAME, FILE_RENAME",
                "delete, DELETE, FILE_DELETE",
                "move, MOVE, FILE_MOVE",
                "copy, COPY, FILE_COPY",
                "uploadUrl, UPLOAD, FILE_UPLOAD",
                "prepareUpload, UPLOAD, FILE_UPLOAD",
                "uploadEmptyFile, UPLOAD, FILE_UPLOAD",
                "newFile, NEW_FILE, FILE_NEW_FILE"
        })
        @DisplayName("拒绝请求并报告缺少的权限，同时记录失败审计")
        void operation_withoutPermission_rejectsAndAuditsFailure(String operation,
                                                                 FileOperatorTypeEnum permission,
                                                                 AuditLogActionEnum auditAction) {
            StorageSourceContextTestSupport.register("local", 7, new DummyFileService(7, "/user/"));

            StorageSourceIllegalOperationBizException exception = assertThrows(
                    StorageSourceIllegalOperationBizException.class, () -> invoke(operation));

            assertEquals(permission.getValue(), exception.getAction());
            assertEquals(1, auditLogService.calls.size());
            assertEquals(auditAction, auditLogService.lastCall().action);
            assertFalse(auditLogService.lastCall().success);
        }

        private void invoke(String operation) throws Exception {
            switch (operation) {
                case "mkdir" -> {
                    NewFolderRequest request = new NewFolderRequest();
                    request.setStorageKey("local");
                    request.setPath("/docs/");
                    request.setName("report");
                    deniedController.mkdir(request);
                }
                case "renameFile" -> {
                    RenameFileRequest request = new RenameFileRequest();
                    request.setStorageKey("local");
                    request.setPath("/docs/");
                    request.setName("a.txt");
                    request.setNewName("b.txt");
                    deniedController.rename(request);
                }
                case "renameFolder" -> {
                    RenameFolderRequest request = new RenameFolderRequest();
                    request.setStorageKey("local");
                    request.setPath("/docs/");
                    request.setName("old");
                    request.setNewName("new");
                    deniedController.renameFolder(request);
                }
                case "delete" -> {
                    BatchDeleteRequest request = new BatchDeleteRequest();
                    request.setStorageKey("local");
                    request.setDeleteItems(List.of(createDeleteItem("/docs/", "a.txt", FileTypeEnum.FILE, null)));
                    deniedController.deleteFile(request);
                }
                case "move", "copy" -> deniedController.moveFile(createMoveOrCopyFolderRequest(), operation, "folder");
                case "uploadUrl" -> deniedController.getUploadFileUrl(createUploadRequest());
                case "prepareUpload" -> deniedController.prepareUploadFile(createUploadRequest());
                case "uploadEmptyFile" -> deniedController.uploadEmptyFile(createUploadRequest());
                case "newFile" -> deniedController.newFile(createNewFileRequest("local", "/docs/", "note", "json"));
                default -> throw new IllegalArgumentException(operation);
            }
        }

        private UploadFileRequest createUploadRequest() {
            UploadFileRequest request = new UploadFileRequest();
            request.setStorageKey("local");
            request.setPath("/docs/");
            request.setName("report.pdf");
            request.setSize(1024L);
            return request;
        }

    }

    private NewFileRequest createNewFileRequest(String storageKey, String path, String name, String templateType) {
        NewFileRequest request = new NewFileRequest();
        request.setStorageKey(storageKey);
        request.setPath(path);
        request.setName(name);
        request.setTemplateType(templateType);
        return request;
    }

    private BatchMoveOrCopyFileRequest createMoveOrCopyFolderRequest() {
        BatchMoveOrCopyFileRequest request = new BatchMoveOrCopyFileRequest();
        request.setStorageKey("local");
        request.setPath("/source/");
        request.setNameList(List.of("secret"));
        request.setTargetPath("/target/");
        request.setTargetNameList(List.of("secret"));
        request.setSrcPathPassword("srcPwd");
        request.setTargetPathPassword("targetPwd");
        request.setSourceFolderPasswordList(List.of("folderPwd"));
        return request;
    }

    private BatchDeleteRequest.DeleteItem createDeleteItem(String path,
                                                           String name,
                                                           FileTypeEnum type,
                                                           String password) {
        BatchDeleteRequest.DeleteItem deleteItem = new BatchDeleteRequest.DeleteItem();
        deleteItem.setPath(path);
        deleteItem.setName(name);
        deleteItem.setType(type);
        deleteItem.setPassword(password);
        return deleteItem;
    }

    private static class StubPasswordConfigService extends PasswordConfigService {

        private Integer lastStorageId;

        private String lastPath;

        private String lastPassword;

        private int callCount;

        private final List<String> callPaths = new java.util.ArrayList<>();

        private VerifyResultDTO nextResult = VerifyResultDTO.success();

        private final Map<String, VerifyResultDTO> resultByPath = new HashMap<>();

        @Override
        public VerifyResultDTO verifyPassword(Integer storageId, String path, String inputPassword) {
            lastStorageId = storageId;
            lastPath = path;
            lastPassword = inputPassword;
            callCount++;
            callPaths.add(path);
            if (resultByPath.containsKey(path)) {
                return resultByPath.get(path);
            }
            return nextResult;
        }

        void reset() {
            lastStorageId = null;
            lastPath = null;
            lastPassword = null;
            callCount = 0;
            callPaths.clear();
            resultByPath.clear();
            nextResult = VerifyResultDTO.success();
        }

    }

    private static class StubAuditLogService extends AuditLogService {

        private final List<AuditCall> calls = new ArrayList<>();

        @Override
        public void success(AuditLogActionEnum action, String resourceType, Object resourceId,
                            String resourceName, String summary, Object detail) {
            calls.add(new AuditCall(action, true, resourceType, resourceId, resourceName, summary, detail));
        }

        @Override
        public void fail(AuditLogActionEnum action, String resourceType, Object resourceId,
                         String resourceName, String summary, Object detail) {
            calls.add(new AuditCall(action, false, resourceType, resourceId, resourceName, summary, detail));
        }

        private AuditCall lastCall() {
            return calls.getLast();
        }

        @SuppressWarnings("unchecked")
        private Map<String, Object> lastDetail() {
            return (Map<String, Object>) lastCall().detail;
        }

        @SuppressWarnings("unchecked")
        private Map<String, Object> detailAt(int index) {
            return (Map<String, Object>) calls.get(index).detail;
        }

        private void reset() {
            calls.clear();
        }

    }

    private static class AuditCall {

        private final AuditLogActionEnum action;

        private final boolean success;

        private final String resourceType;

        private final Object resourceId;

        private final String resourceName;

        private final String summary;

        private final Object detail;

        private AuditCall(AuditLogActionEnum action, boolean success, String resourceType, Object resourceId,
                          String resourceName, String summary, Object detail) {
            this.action = action;
            this.success = success;
            this.resourceType = resourceType;
            this.resourceId = resourceId;
            this.resourceName = resourceName;
            this.summary = summary;
            this.detail = detail;
        }

    }

    private static class DummyFileService extends AbstractBaseFileService<DummyStorageParam> {

        private final String basePath;

        private boolean newFolderResult;

        private boolean moveFileResult;

        private boolean moveFolderResult;

        private boolean renameFolderResult;

        private String uploadUrl;

        private RuntimeException uploadException;

        private String lastNewFolderPath;

        private String lastNewFolderName;

        private String lastDeleteFileName;

        private String lastDeleteFolderName;

        private String lastMoveSourcePath;

        private String lastMoveSourceName;

        private String lastMoveTargetPath;

        private String lastMoveTargetName;

        private String lastRenameFolderPath;

        private String lastRenameFolderName;

        private String lastRenameFolderNewName;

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
            lastNewFolderPath = path;
            lastNewFolderName = name;
            return newFolderResult;
        }

        @Override
        public boolean deleteFile(String path, String name) {
            lastDeleteFileName = name;
            return true;
        }

        @Override
        public boolean deleteFolder(String path, String name) {
            lastDeleteFolderName = name;
            return true;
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
            lastMoveSourcePath = path;
            lastMoveSourceName = name;
            lastMoveTargetPath = targetPath;
            lastMoveTargetName = targetName;
            return moveFileResult;
        }

        @Override
        public boolean moveFolder(String path, String name, String targetPath, String targetName) {
            lastMoveSourcePath = path;
            lastMoveSourceName = name;
            lastMoveTargetPath = targetPath;
            lastMoveTargetName = targetName;
            return moveFolderResult;
        }

        @Override
        public boolean renameFile(String path, String name, String newName) {
            return false;
        }

        @Override
        public boolean renameFolder(String path, String name, String newName) {
            lastRenameFolderPath = path;
            lastRenameFolderName = name;
            lastRenameFolderNewName = newName;
            return renameFolderResult;
        }

        @Override
        public String getUploadUrl(String path, String name, Long size) {
            if (uploadException != null) {
                throw uploadException;
            }
            return uploadUrl;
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

    private static class DummyProxyFileService extends AbstractProxyTransferService<ProxyTransferParam> {

        private final String basePath;

        private FileItemResult fileItemResult;

        private RuntimeException fileItemException;

        private final java.util.Set<String> existingPathAndNames = new java.util.HashSet<>();

        private String lastUploadPathAndName;

        private Long lastUploadSize;

        private byte[] lastUploadBytes;

        DummyProxyFileService(Integer storageId, String basePath) {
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
            if (fileItemException != null) {
                throw fileItemException;
            }
            if (existingPathAndNames.contains(pathAndName)) {
                FileItemResult item = new FileItemResult();
                item.setType(FileTypeEnum.FILE);
                return item;
            }
            return fileItemResult;
        }

        void registerExisting(String pathAndName) {
            existingPathAndNames.add(pathAndName);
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
        public void uploadFile(String pathAndName, InputStream inputStream, Long size) throws Exception {
            this.lastUploadPathAndName = pathAndName;
            this.lastUploadSize = size;
            this.lastUploadBytes = inputStream.readAllBytes();
        }

        @Override
        public ResponseEntity<Resource> downloadToStream(String pathAndName) {
            return null;
        }

    }

    private static class DummyStorageParam implements IStorageParam {
    }

}