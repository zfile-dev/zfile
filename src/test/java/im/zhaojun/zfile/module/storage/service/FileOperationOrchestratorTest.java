package im.zhaojun.zfile.module.storage.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.biz.FilePathSecurityBizException;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.storage.driver.StoragePath;
import im.zhaojun.zfile.module.storage.extension.ProtectedPathGuard;
import im.zhaojun.zfile.module.storage.extension.UploadRules;
import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.enums.UploadConflictStrategyEnum;
import im.zhaojun.zfile.module.storage.model.result.UploadConflictDecision;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.module.storage.service.base.AbstractProxyTransferService;
import im.zhaojun.zfile.module.storage.service.base.BatchMoveSupport;
import im.zhaojun.zfile.module.storage.service.upload.UploadConflictResolveService;
import im.zhaojun.zfile.module.storage.service.upload.UploadConflictStrategyContext;
import im.zhaojun.zfile.module.storage.service.upload.UploadWriteLockService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.Lock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link FileOperationOrchestrator} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("FileOperationOrchestrator 单元测试")
class FileOperationOrchestratorTest {

    @Mock
    private AbstractBaseFileService<?> fileService;

    @Mock
    private AbstractProxyTransferService<?> proxyService;

    @Mock
    private StoragePermissionService storagePermissionService;

    @Mock
    private ActiveContentSecurityService activeContentSecurityService;

    @Mock
    private ProtectedPathGuard protectedPathGuard;

    @Mock
    private BatchMoveSupport driver;

    @Mock
    private UploadRules uploadRules;

    @Mock
    private StorageSourceService storageSourceService;

    @Mock
    private UploadConflictResolveService uploadConflictResolveService;

    @Spy
    private UploadWriteLockService uploadWriteLockService = new UploadWriteLockService();

    @InjectMocks
    private FileOperationOrchestrator orchestrator;

    @Test
    @DisplayName("批量移动逐项执行路径规则，保留被拒条目与驱动失败的各自原因")
    void nativeMovePreservesPerItemFailures() {
        when(fileService.getCurrentUserBasePath()).thenReturn("/");
        doAnswer(invocation -> {
            if ("/a/locked".equals(invocation.getArgument(0))) {
                throw new IllegalStateException("路径受保护");
            }
            return null;
        }).when(protectedPathGuard).checkMutablePath(any());
        when(driver.moveBatch("/a", List.of("ok", "gone"), "/b", FileTypeEnum.FILE))
                .thenReturn(Map.of("gone", "条目已移动"));

        var failed = orchestrator.moveBatch(fileService, driver, "/a", List.of("ok", "locked", "gone"), "/b",
                FileTypeEnum.FILE);

        assertEquals(Map.of("locked", "路径受保护", "gone", "条目已移动"), failed);
    }

    @ParameterizedTest
    @CsvSource(value = {"file, NULL", "file, ''", "file, '  '", "folder, NULL", "folder, ''", "folder, '  '"},
            nullValues = "NULL")
    @DisplayName("删除名称为空时拒绝，不调用存储源删除父目录")
    void delete_blankName_shouldRejectWithoutTouchingStorage(String type, String name) {
        BizException exception = assertThrows(BizException.class, () -> {
            if ("file".equals(type)) {
                orchestrator.deleteFile(fileService, "/", name);
            } else {
                orchestrator.deleteFolder(fileService, "/", name);
            }
        });

        assertEquals(ErrorCode.BIZ_FILE_PATH_ILLEGAL.getCode(), exception.getCode());
        verifyNoInteractions(fileService);
    }

    @ParameterizedTest
    @CsvSource({"newFolder", "deleteFile", "deleteFolder", "renameFile", "renameFolder", "moveFile", "moveFolder",
            "copyFile", "copyFolder", "getUploadUrl", "uploadFile"})
    @DisplayName("路径或名称含 .. 段时拒绝写操作，不调用存储源")
    void writeOperation_relativePathSegment_shouldRejectWithoutTouchingStorage(String operation) throws Exception {
        assertThrows(FilePathSecurityBizException.class, () -> {
            switch (operation) {
                case "newFolder" -> orchestrator.newFolder(fileService, "/docs/", "..");
                case "deleteFile" -> orchestrator.deleteFile(fileService, "/docs/../other/", "a.txt");
                case "deleteFolder" -> orchestrator.deleteFolder(fileService, "/docs/../other/", "dir");
                case "renameFile" -> orchestrator.renameFile(fileService, "/docs/", "a.txt", "..");
                case "renameFolder" -> orchestrator.renameFolder(fileService, "/docs/", "dir", "..");
                case "moveFile" -> orchestrator.moveFile(fileService, "/docs/", "a.txt", "/docs/../other/", "a.txt");
                case "moveFolder" -> orchestrator.moveFolder(fileService, "/docs/", "dir", "/docs/../other/", "dir");
                case "copyFile" -> orchestrator.copyFile(fileService, "/docs/", "a.txt", "/docs/../other/", "a.txt");
                case "copyFolder" -> orchestrator.copyFolder(fileService, "/docs/", "dir", "/docs/../other/", "dir");
                case "getUploadUrl" -> orchestrator.getUploadUrl(fileService, "/docs/../other/", "a.txt", 3L);
                case "uploadFile" -> orchestrator.uploadFile(proxyService, "/docs/../../other/a.txt",
                        InputStream.nullInputStream(), 3L);
                default -> throw new IllegalArgumentException(operation);
            }
        });

        verify(fileService, never()).newFolder(any(), any());
        verify(fileService, never()).deleteFile(any(), any());
        verify(fileService, never()).deleteFolder(any(), any());
        verify(fileService, never()).renameFile(any(), any(), any());
        verify(fileService, never()).renameFolder(any(), any(), any());
        verify(fileService, never()).moveFile(any(), any(), any(), any());
        verify(fileService, never()).moveFolder(any(), any(), any(), any());
        verify(fileService, never()).copyFile(any(), any(), any(), any());
        verify(fileService, never()).copyFolder(any(), any(), any(), any());
        verify(fileService, never()).getUploadUrl(any(), any(), any());
        verify(proxyService, never()).uploadFile(any(), any(), any());
    }

    @Nested
    @DisplayName("uploadFileWithConflictStrategy")
    class UploadFileWithConflictStrategyTest {

        @org.junit.jupiter.api.BeforeEach
        void useUserRoot() {
            when(proxyService.getCurrentUserBasePath()).thenReturn("/xiaomi");
        }

        @Test
        @DisplayName("冲突决策为跳过时不打开上传内容也不写入")
        void uploadFileWithConflictStrategy_skipped_shouldNotOpenContentOrWrite() throws Exception {
            when(uploadConflictResolveService.resolve(proxyService, "/docs/", "a.txt", UploadConflictStrategyEnum.SKIP))
                    .thenReturn(UploadConflictDecision.skipped("/docs/", "a.txt"));
            AtomicBoolean opened = new AtomicBoolean();

            orchestrator.uploadFileWithConflictStrategy(proxyService, "/docs/", "a.txt",
                    UploadConflictStrategyEnum.SKIP, 3L, target -> {
                        opened.set(true);
                        return InputStream.nullInputStream();
                    });

            assertFalse(opened.get());
            verify(proxyService, never()).uploadFile(any(), any(), any());
        }

        @Test
        @DisplayName("按冲突决策的最终文件名写入，写入期间绑定冲突策略，写入后关闭上传内容")
        void uploadFileWithConflictStrategy_upload_shouldWriteFinalNameWithinStrategyScope() throws Exception {
            when(uploadConflictResolveService.resolve(proxyService, "/docs/", "a.txt", UploadConflictStrategyEnum.RENAME))
                    .thenReturn(UploadConflictDecision.upload("/docs/", "a.txt", "a(1).txt"));
            when(proxyService.wrapProxyUploadInputStream(any())).thenAnswer(invocation -> invocation.getArgument(0));
            AtomicReference<UploadConflictStrategyEnum> strategyDuringWrite = new AtomicReference<>();
            Lock finalLock = uploadWriteLockService.getLock(proxyService.getStorageId(), new StoragePath("/xiaomi/docs/a(1).txt"));
            doAnswer(invocation -> {
                assertFalse(tryLockFromAnotherThread(finalLock));
                strategyDuringWrite.set(UploadConflictStrategyContext.current());
                return null;
            }).when(proxyService).uploadFile(eq("/docs/a(1).txt"), any(), eq(3L));
            CloseTrackingInputStream content = new CloseTrackingInputStream();

            orchestrator.uploadFileWithConflictStrategy(proxyService, "/docs/", "a.txt",
                    UploadConflictStrategyEnum.RENAME, 3L, target -> content);

            assertEquals(UploadConflictStrategyEnum.RENAME, strategyDuringWrite.get());
            assertTrue(content.closed);
        }

        @Test
        @DisplayName("冲突决策与写入期间持有目标写入锁，写入完成后释放")
        void uploadFileWithConflictStrategy_upload_shouldHoldTargetLockUntilWritten() throws Exception {
            Lock targetLock = uploadWriteLockService.getLock(proxyService.getStorageId(), new StoragePath("/xiaomi/docs/a.txt"));
            List<Boolean> lockAvailable = new ArrayList<>();
            when(uploadConflictResolveService.resolve(proxyService, "/docs/", "a.txt", UploadConflictStrategyEnum.OVERWRITE))
                    .thenAnswer(invocation -> {
                        lockAvailable.add(tryLockFromAnotherThread(targetLock));
                        return UploadConflictDecision.upload("/docs/", "a.txt", "a.txt");
                    });
            when(proxyService.wrapProxyUploadInputStream(any())).thenAnswer(invocation -> invocation.getArgument(0));
            doAnswer(invocation -> {
                lockAvailable.add(tryLockFromAnotherThread(targetLock));
                return null;
            }).when(proxyService).uploadFile(eq("/docs/a.txt"), any(), eq(3L));

            orchestrator.uploadFileWithConflictStrategy(proxyService, "/docs/", "a.txt",
                    UploadConflictStrategyEnum.OVERWRITE, 3L, target -> InputStream.nullInputStream());

            lockAvailable.add(tryLockFromAnotherThread(targetLock));
            assertEquals(List.of(false, false, true), lockAvailable);
        }

        @Test
        @DisplayName("冲突决策抛出异常时释放目标写入锁")
        void uploadFileWithConflictStrategy_resolveFailed_shouldReleaseTargetLock() throws Exception {
            when(uploadConflictResolveService.resolve(proxyService, "/docs/", "a.txt", UploadConflictStrategyEnum.FAIL_ON_EXIST))
                    .thenThrow(new BizException(ErrorCode.BIZ_FILE_ALREADY_EXIST));

            assertThrows(BizException.class, () -> orchestrator.uploadFileWithConflictStrategy(proxyService,
                    "/docs/", "a.txt", UploadConflictStrategyEnum.FAIL_ON_EXIST, 3L, target -> InputStream.nullInputStream()));

            assertTrue(tryLockFromAnotherThread(uploadWriteLockService.getLock(proxyService.getStorageId(), new StoragePath("/xiaomi/docs/a.txt"))));
        }

        private boolean tryLockFromAnotherThread(Lock lock) throws Exception {
            return CompletableFuture.supplyAsync(() -> {
                boolean acquired = lock.tryLock();
                if (acquired) {
                    lock.unlock();
                }
                return acquired;
            }).get(5, TimeUnit.SECONDS);
        }

    }

    private static class CloseTrackingInputStream extends ByteArrayInputStream {

        private boolean closed;

        CloseTrackingInputStream() {
            super(new byte[]{1, 2, 3});
        }

        @Override
        public void close() {
            closed = true;
        }

    }

}