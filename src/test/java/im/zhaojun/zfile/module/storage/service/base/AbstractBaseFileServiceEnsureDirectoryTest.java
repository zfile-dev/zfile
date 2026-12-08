package im.zhaojun.zfile.module.storage.service.base;

import im.zhaojun.zfile.module.storage.model.enums.FileTypeEnum;
import im.zhaojun.zfile.module.storage.model.result.FileItemResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link AbstractBaseFileService#ensureDirectoryInStorageRoot} 单元测试。
 *
 * @author zhaojun
 */
@DisplayName("存储根目录下确保目录存在")
class AbstractBaseFileServiceEnsureDirectoryTest {

    @Test
    @DisplayName("列举失败直接抛出且不执行创建")
    void ensureDirectoryInStorageRoot_listFailure() throws Exception {
        AbstractBaseFileService<?> service = mock(AbstractBaseFileService.class, CALLS_REAL_METHODS);
        Exception failure = new java.io.IOException("connection failed");
        when(service.fileList("/")).thenThrow(failure);
        assertSame(failure, assertThrows(Exception.class, () -> service.ensureDirectoryInStorageRoot("/a")));
        verify(service, never()).newFolder(anyString(), anyString());
    }

    @Test
    @DisplayName("并发创建后确认存在视为成功")
    void ensureDirectoryInStorageRoot_concurrentCreate() throws Exception {
        AbstractBaseFileService<?> service = mock(AbstractBaseFileService.class, CALLS_REAL_METHODS);
        FileItemResult folder = new FileItemResult();
        folder.setName("a");
        folder.setType(FileTypeEnum.FOLDER);
        when(service.fileList("/")).thenReturn(List.of(), List.of(folder));
        when(service.newFolder("/", "a")).thenThrow(new IllegalStateException("already exists"));
        service.ensureDirectoryInStorageRoot("/a");
        verify(service).newFolder("/", "a");
    }

    @Test
    @DisplayName("创建失败保留原始异常及二次检查原因")
    void ensureDirectoryInStorageRoot_createFailure() throws Exception {
        AbstractBaseFileService<?> service = mock(AbstractBaseFileService.class, CALLS_REAL_METHODS);
        when(service.fileList("/")).thenReturn(List.of());
        RuntimeException failure = new IllegalStateException("permission denied");
        when(service.newFolder("/", "a")).thenThrow(failure);
        assertSame(failure, assertThrows(Exception.class, () -> service.ensureDirectoryInStorageRoot("/a")));
        assertEquals(1, failure.getSuppressed().length);
    }

}