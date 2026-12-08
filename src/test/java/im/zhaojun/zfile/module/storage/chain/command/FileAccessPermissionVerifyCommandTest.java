package im.zhaojun.zfile.module.storage.chain.command;

import im.zhaojun.zfile.core.exception.biz.StorageSourceFileForbiddenAccessBizException;
import im.zhaojun.zfile.module.filter.service.FilterConfigService;
import im.zhaojun.zfile.module.storage.chain.FileContext;
import im.zhaojun.zfile.module.storage.model.request.base.FileListRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

/**
 * {@link FileAccessPermissionVerifyCommand} 单元测试。
 *
 * @author zhaojun
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("FileAccessPermissionVerifyCommand 单元测试")
class FileAccessPermissionVerifyCommandTest {

    @Mock
    private FilterConfigService filterConfigService;

    @InjectMocks
    private FileAccessPermissionVerifyCommand command;

    @Nested
    @DisplayName("execute")
    class ExecuteTest {

        @Test
        @DisplayName("目录可访问时应通过校验")
        void execute_accessiblePath_shouldContinue() {
            FileContext context = createContext("/docs/");
            when(filterConfigService.checkFileIsInaccessible(1, "/docs/")).thenReturn(false);

            assertDoesNotThrow(() -> command.execute(context));
        }

        @Test
        @DisplayName("目录不可访问时应抛出禁止访问异常")
        void execute_inaccessiblePath_shouldThrow() {
            FileContext context = createContext("/private/");
            when(filterConfigService.checkFileIsInaccessible(1, "/private/")).thenReturn(true);

            assertThrows(StorageSourceFileForbiddenAccessBizException.class, () -> command.execute(context));
        }

    }

    private FileContext createContext(String path) {
        FileListRequest request = new FileListRequest();
        request.setPath(path);
        return FileContext.builder()
                .storageId(1)
                .fileListRequest(request)
                .build();
    }

}