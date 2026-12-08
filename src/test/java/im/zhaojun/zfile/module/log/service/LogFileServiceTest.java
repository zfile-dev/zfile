package im.zhaojun.zfile.module.log.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.log.model.LogFileDescriptor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * {@link LogFileService} 单元测试。
 *
 * @author zhaojun
 */
@DisplayName("LogFileService 单元测试")
class LogFileServiceTest {

    @TempDir
    private Path tempDir;

    @Nested
    @DisplayName("listFiles")
    class ListFilesTest {

        @Test
        @DisplayName("只返回白名单内存在的日志文件")
        void listFiles_shouldReturnExistingAllowedFilesOnly() throws IOException {
            LogFileService service = createService();
            Files.writeString(tempDir.resolve("zfile.log"), "main", StandardCharsets.UTF_8);
            Files.writeString(tempDir.resolve("other.log"), "ignored", StandardCharsets.UTF_8);

            List<LogFileDescriptor> result = service.listFiles();

            assertEquals(1, result.size());
            assertEquals("zfile.log", result.get(0).getFileKey());
            assertEquals(4L, result.get(0).getSizeBytes());
            assertTrue(result.get(0).getLastModified() > 0L);
        }

    }

    @Nested
    @DisplayName("resolve")
    class ResolveTest {

        @Test
        @DisplayName("白名单日志存在时应返回规范化路径")
        void resolve_allowedExistingFile_shouldReturnPath() throws IOException {
            LogFileService service = createService();
            Files.writeString(tempDir.resolve("zfile-error.log"), "error", StandardCharsets.UTF_8);

            Path result = service.resolve("zfile-error.log");

            assertEquals(tempDir.resolve("zfile-error.log").toAbsolutePath().normalize(), result);
        }

        @Test
        @DisplayName("非白名单 fileKey 应抛出非法日志文件异常")
        void resolve_notAllowedFileKey_shouldThrowInvalidLogFile() {
            LogFileService service = createService();

            BizException exception = assertThrows(BizException.class,
                    () -> service.resolve("../zfile.log"));

            assertEquals(ErrorCode.BIZ_LOG_FILE_INVALID.getCode(), exception.getCode());
        }

        @Test
        @DisplayName("白名单日志不存在时应抛出不存在异常")
        void resolve_allowedButMissing_shouldThrowNotExist() {
            LogFileService service = createService();

            BizException exception = assertThrows(BizException.class,
                    () -> service.resolve("zfile.log"));

            assertEquals(ErrorCode.BIZ_LOG_FILE_NOT_EXIST.getCode(), exception.getCode());
        }

    }

    private LogFileService createService() {
        return new LogFileService(tempDir.toString());
    }

}