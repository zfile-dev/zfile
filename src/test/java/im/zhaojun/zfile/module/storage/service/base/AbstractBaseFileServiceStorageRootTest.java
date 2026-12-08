package im.zhaojun.zfile.module.storage.service.base;

import im.zhaojun.zfile.core.exception.biz.InitializeStorageSourceBizException;
import im.zhaojun.zfile.module.storage.context.StorageContextFlag;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

/**
 * {@link AbstractBaseFileService#fileListInStorageRoot} 单元测试。
 *
 * @author zhaojun
 */
@DisplayName("存储源根口径列目录")
class AbstractBaseFileServiceStorageRootTest {

    @Test
    @DisplayName("列目录期间应激活存储源根上下文并在成功后清理")
    void fileListInStorageRoot_success_shouldSetAndClearContext() throws Exception {
        AbstractBaseFileService<?> fileService = mock(AbstractBaseFileService.class, CALLS_REAL_METHODS);
        doAnswer(invocation -> {
            assertTrue(StorageContextFlag.ROOT_IO.isActive());
            assertTrue(StorageContextFlag.ROOT_BROWSE.isActive());
            assertFalse(fileService.shouldGenerateFileDownloadUrl());
            return List.<FileItemResult>of();
        }).when(fileService).fileList(anyString());

        fileService.fileListInStorageRoot("/team");

        assertFalse(StorageContextFlag.ROOT_IO.isActive());
        assertFalse(StorageContextFlag.ROOT_BROWSE.isActive());
        assertTrue(fileService.shouldGenerateFileDownloadUrl());
    }

    @Test
    @DisplayName("列目录异常时也应清理存储源根上下文")
    void fileListInStorageRoot_failure_shouldClearContext() throws Exception {
        AbstractBaseFileService<?> fileService = mock(AbstractBaseFileService.class, CALLS_REAL_METHODS);
        doAnswer(invocation -> {
            assertTrue(StorageContextFlag.ROOT_IO.isActive());
            assertTrue(StorageContextFlag.ROOT_BROWSE.isActive());
            throw new IllegalStateException("list failed");
        }).when(fileService).fileList(anyString());

        assertThrows(IllegalStateException.class, () -> fileService.fileListInStorageRoot("/team"));

        assertFalse(StorageContextFlag.ROOT_IO.isActive());
        assertFalse(StorageContextFlag.ROOT_BROWSE.isActive());
    }

    @Test
    @DisplayName("读取文件项期间应禁止生成下载地址并在完成后清理上下文")
    void getFileItemInStorageRoot_shouldSetAndClearBrowseContext() {
        AbstractProxyTransferService<?> fileService = mock(AbstractProxyTransferService.class, CALLS_REAL_METHODS);
        FileItemResult expected = new FileItemResult();
        doAnswer(invocation -> {
            assertTrue(StorageContextFlag.ROOT_IO.isActive());
            assertTrue(StorageContextFlag.ROOT_BROWSE.isActive());
            assertFalse(fileService.shouldGenerateFileDownloadUrl());
            return expected;
        }).when(fileService).getFileItem("/team");

        FileItemResult actual = fileService.getFileItemInStorageRoot("/team");

        assertSame(expected, actual);
        assertFalse(StorageContextFlag.ROOT_IO.isActive());
        assertFalse(StorageContextFlag.ROOT_BROWSE.isActive());
    }

    @Test
    @DisplayName("连接测试应使用存储源根口径并标记初始化成功")
    void testConnection_shouldUseStorageRootAndMarkInitialized() throws Exception {
        AbstractBaseFileService<?> fileService = mock(AbstractBaseFileService.class, CALLS_REAL_METHODS);
        doAnswer(invocation -> {
            assertTrue(StorageContextFlag.ROOT_IO.isActive());
            assertTrue(StorageContextFlag.ROOT_BROWSE.isActive());
            return List.<FileItemResult>of();
        }).when(fileService).fileList("/");

        fileService.testConnection();

        assertTrue(fileService.isInitialized());
        assertFalse(StorageContextFlag.ROOT_IO.isActive());
        assertFalse(StorageContextFlag.ROOT_BROWSE.isActive());
    }

    @Test
    @DisplayName("连接测试失败后应清理存储源根上下文")
    void testConnection_failure_shouldClearStorageRootContext() throws Exception {
        AbstractBaseFileService<?> fileService = mock(AbstractBaseFileService.class, CALLS_REAL_METHODS);
        doAnswer(invocation -> {
            assertTrue(StorageContextFlag.ROOT_IO.isActive());
            assertTrue(StorageContextFlag.ROOT_BROWSE.isActive());
            throw new IllegalStateException("list failed");
        }).when(fileService).fileList("/");

        assertThrows(InitializeStorageSourceBizException.class, fileService::testConnection);

        assertFalse(fileService.isInitialized());
        assertFalse(StorageContextFlag.ROOT_IO.isActive());
        assertFalse(StorageContextFlag.ROOT_BROWSE.isActive());
    }

}