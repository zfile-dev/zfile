package im.zhaojun.zfile.module.storage.service.upload;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.exception.status.NotFoundAccessException;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.UploadConflictStrategyEnum;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import im.zhaojun.zfile.module.storage.model.result.UploadConflictDecision;
import im.zhaojun.zfile.module.storage.service.StoragePermissionService;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link UploadConflictResolveService} 单元测试.
 *
 * @author zhaojun
 */
@DisplayName("UploadConflictResolveService 单元测试")
class UploadConflictResolveServiceTest {

    private final UploadConflictResolveService service = new UploadConflictResolveService();

    private final StoragePermissionService storagePermissionService = mock(StoragePermissionService.class);

    @BeforeEach
    void setUp() {
        org.springframework.test.util.ReflectionTestUtils.setField(
                service, "storagePermissionService", storagePermissionService);
    }

    @Nested
    @DisplayName("resolve")
    class ResolveTest {

        @Test
        @DisplayName("RENAME 遇到普通扩展名时应插入序号")
        void resolve_renameFileWithExtension() {
            AbstractBaseFileService<?> fileService = mock(AbstractBaseFileService.class);
            when(fileService.getFileItem("/docs/file.txt")).thenReturn(file("file.txt"));
            when(fileService.getFileItem("/docs/file(1).txt")).thenReturn(null);

            UploadConflictDecision decision = service.resolve(fileService, "/docs/", "file.txt", UploadConflictStrategyEnum.RENAME);

            assertEquals("file(1).txt", decision.getName());
            assertTrue(decision.isRenamed());
        }

        @Test
        @DisplayName("RENAME 遇到 tar.gz 时应保留最后一段扩展名")
        void resolve_renameTarGz() {
            AbstractBaseFileService<?> fileService = mock(AbstractBaseFileService.class);
            when(fileService.getFileItem("/docs/archive.tar.gz")).thenReturn(file("archive.tar.gz"));
            when(fileService.getFileItem("/docs/archive.tar(1).gz")).thenReturn(null);

            UploadConflictDecision decision = service.resolve(fileService, "/docs/", "archive.tar.gz", UploadConflictStrategyEnum.RENAME);

            assertEquals("archive.tar(1).gz", decision.getName());
        }

        @Test
        @DisplayName("RENAME 遇到隐藏文件和无扩展名文件时应在末尾追加序号")
        void resolve_renameHiddenAndNoExtension() {
            AbstractBaseFileService<?> fileService = mock(AbstractBaseFileService.class);
            when(fileService.getFileItem("/docs/.env")).thenReturn(file(".env"));
            when(fileService.getFileItem("/docs/.env(1)")).thenReturn(null);
            when(fileService.getFileItem("/docs/README")).thenReturn(file("README"));
            when(fileService.getFileItem("/docs/README(1)")).thenReturn(null);

            assertEquals(".env(1)", service.resolve(fileService, "/docs/", ".env", UploadConflictStrategyEnum.RENAME).getName());
            assertEquals("README(1)", service.resolve(fileService, "/docs/", "README", UploadConflictStrategyEnum.RENAME).getName());
        }

        @Test
        @DisplayName("RENAME 写入时原名已空应直接使用原名")
        void resolve_renameOriginalNowEmpty() {
            AbstractBaseFileService<?> fileService = mock(AbstractBaseFileService.class);
            when(fileService.getFileItem("/docs/a.txt")).thenReturn(null);

            UploadConflictDecision decision = service.resolve(fileService, "/docs/", "a.txt", UploadConflictStrategyEnum.RENAME);

            assertEquals("a.txt", decision.getName());
            assertFalse(decision.isRenamed());
        }

        @Test
        @DisplayName("存储驱动抛出文件不存在时视为无冲突")
        void resolve_notFoundException() {
            AbstractBaseFileService<?> fileService = mock(AbstractBaseFileService.class);
            when(fileService.getFileItem("/docs/a.txt"))
                    .thenThrow(new NotFoundAccessException(ErrorCode.BIZ_FILE_NOT_EXIST));

            UploadConflictDecision decision = service.resolve(
                    fileService, "/docs/", "a.txt", UploadConflictStrategyEnum.OVERWRITE);

            assertEquals("a.txt", decision.getName());
            assertFalse(decision.isRenamed());
        }

        @Test
        @DisplayName("FAIL_ON_EXIST 遇到已存在文件应抛出文件已存在")
        void resolve_failOnExist() {
            AbstractBaseFileService<?> fileService = mock(AbstractBaseFileService.class);
            when(fileService.getFileItem("/docs/a.txt")).thenReturn(file("a.txt"));

            BizException exception = assertThrows(BizException.class,
                    () -> service.resolve(fileService, "/docs/", "a.txt", UploadConflictStrategyEnum.FAIL_ON_EXIST));

            assertEquals(ErrorCode.BIZ_FILE_ALREADY_EXIST.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("OVERWRITE 遇到同名目录应抛出文件已存在")
        void resolve_directoryConflict() {
            AbstractBaseFileService<?> fileService = mock(AbstractBaseFileService.class);
            when(fileService.getFileItem("/docs/a.txt")).thenReturn(folder("a.txt"));

            BizException exception = assertThrows(BizException.class,
                    () -> service.resolve(fileService, "/docs/", "a.txt", UploadConflictStrategyEnum.OVERWRITE));

            assertEquals(ErrorCode.BIZ_FILE_ALREADY_EXIST.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("SKIP 遇到已存在文件时返回跳过决策")
        void resolve_skipExistingFile_returnsSkipped() {
            AbstractBaseFileService<?> fileService = mock(AbstractBaseFileService.class);
            when(fileService.getFileItem("/docs/a.txt")).thenReturn(file("a.txt"));

            UploadConflictDecision decision = service.resolve(
                    fileService, "/docs/", "a.txt", UploadConflictStrategyEnum.SKIP);

            assertTrue(decision.isSkipped());
            assertEquals("a.txt", decision.getName());
            verify(storagePermissionService, org.mockito.Mockito.never())
                    .check(fileService, im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum.UPLOAD_OVERWRITE);
        }

        @Test
        @DisplayName("未指定策略时按 OVERWRITE 处理并校验覆盖权限")
        void resolve_nullStrategy_defaultsToOverwrite() {
            AbstractBaseFileService<?> fileService = mock(AbstractBaseFileService.class);
            when(fileService.getFileItem("/docs/a.txt")).thenReturn(file("a.txt"));

            UploadConflictDecision decision = service.resolve(fileService, "/docs/", "a.txt", null);

            assertFalse(decision.isSkipped());
            assertEquals("a.txt", decision.getName());
            verify(storagePermissionService).check(
                    fileService, im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum.UPLOAD_OVERWRITE);
        }

        @Test
        @DisplayName("覆盖权限拒绝时不返回覆盖决策")
        void resolve_overwritePermissionDenied_throws() {
            AbstractBaseFileService<?> fileService = mock(AbstractBaseFileService.class);
            when(fileService.getFileItem("/docs/a.txt")).thenReturn(file("a.txt"));
            BizException denied = new BizException(ErrorCode.BIZ_STORAGE_SOURCE_ILLEGAL_OPERATION, "没有覆盖权限");
            doThrow(denied).when(storagePermissionService).check(
                    fileService, im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum.UPLOAD_OVERWRITE);

            BizException exception = assertThrows(BizException.class,
                    () -> service.resolve(fileService, "/docs/", "a.txt", UploadConflictStrategyEnum.OVERWRITE));

            assertEquals(denied, exception);
        }

        @Test
        @DisplayName("查询冲突时遇到其他业务异常应继续抛出")
        void resolve_otherLookupException_propagates() {
            AbstractBaseFileService<?> fileService = mock(AbstractBaseFileService.class);
            BizException failure = new BizException(ErrorCode.SYSTEM_ERROR, "存储源不可用");
            when(fileService.getFileItem("/docs/a.txt")).thenThrow(failure);

            BizException exception = assertThrows(BizException.class,
                    () -> service.resolve(fileService, "/docs/", "a.txt", UploadConflictStrategyEnum.SKIP));

            assertEquals(failure, exception);
        }

        @Test
        @DisplayName("所有重命名候选均冲突时抛出文件已存在")
        void resolve_renameExhausted_throws() {
            AbstractBaseFileService<?> fileService = mock(AbstractBaseFileService.class);
            when(fileService.getFileItem(org.mockito.ArgumentMatchers.startsWith("/docs/a(")))
                    .thenReturn(file("occupied"));
            when(fileService.getFileItem("/docs/a.txt")).thenReturn(file("a.txt"));

            BizException exception = assertThrows(BizException.class,
                    () -> service.resolve(fileService, "/docs/", "a.txt", UploadConflictStrategyEnum.RENAME));

            assertEquals(ErrorCode.BIZ_FILE_ALREADY_EXIST.getCode(), exception.getCode());
        }

    }

    @Test
    @DisplayName("建议名应考虑同批次占位")
    void reserveSuggestedName_batchReservation() {
        Set<String> existingNames = Set.of("a.txt");
        Set<String> reservedNames = new HashSet<>();

        assertEquals("a(1).txt", service.reserveSuggestedName(existingNames, reservedNames, "a.txt"));
        assertEquals("a(2).txt", service.reserveSuggestedName(existingNames, reservedNames, "a.txt"));
    }

    private FileItemResult file(String name) {
        FileItemResult item = new FileItemResult();
        item.setName(name);
        item.setType(FileTypeEnum.FILE);
        return item;
    }

    private FileItemResult folder(String name) {
        FileItemResult item = new FileItemResult();
        item.setName(name);
        item.setType(FileTypeEnum.FOLDER);
        return item;
    }

}