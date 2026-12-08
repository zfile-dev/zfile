package im.zhaojun.zfile.module.log.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.log.model.LogContentResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("日志尾部读取器")
class LogTailReaderTest {

    @TempDir
    private Path tempDir;

    private final LogTailReader reader = new LogTailReader();

    @Nested
    @DisplayName("tailLines")
    class TailLinesTest {

        @Test
        @DisplayName("空文件返回空行和 0 偏移")
        void tailLines_emptyFile() throws IOException {
            Path path = writeLog("");

            LogContentResult result = reader.tailLines(path, 10);

            assertEquals(0L, result.getFromOffset());
            assertEquals(0L, result.getNextOffset());
            assertTrue(result.getLines().isEmpty());
            assertFalse(result.getHasMore());
        }

        @Test
        @DisplayName("读取最后 N 行并兼容 CRLF")
        void tailLines_lastLinesWithCrlf() throws IOException {
            Path path = writeLog("one\r\ntwo\r\nthree\r\n");

            LogContentResult result = reader.tailLines(path, 2);

            assertEquals(List.of("two", "three"), result.getLines());
            assertEquals(Files.size(path), result.getNextOffset());
            assertFalse(result.getHasMore());
        }

        @ParameterizedTest(name = "lines={0}")
        @ValueSource(ints = {0, -1, 2001})
        @DisplayName("行数超出 1 到 2000 时报请求参数错误")
        void tailLines_lineCountOutOfRange_rejects(int lines) throws IOException {
            Path path = writeLog("one\n");

            BizException ex = assertThrows(BizException.class, () -> reader.tailLines(path, lines));

            assertEquals(ErrorCode.BIZ_BAD_REQUEST.getCode(), ex.getCode());
        }

        @Test
        @DisplayName("末尾未写完的半行不返回，下次偏移停在该行开头")
        void tailLines_partialLastLine_excludedFromResult() throws IOException {
            Path path = writeLog("one\ntwo\nthr");

            LogContentResult result = reader.tailLines(path, 10);

            assertEquals(List.of("one", "two"), result.getLines());
            assertEquals("one\ntwo\n".getBytes(StandardCharsets.UTF_8).length, result.getNextOffset());
        }

    }

    @Nested
    @DisplayName("readFromOffset")
    class ReadFromOffsetTest {

        @Test
        @DisplayName("超过行数上限的行留在下次偏移之后，续读不丢行")
        void readFromOffset_limitLines_keepsRemainingLinesForNextRead() throws IOException {
            Path path = writeLog("one\ntwo\nthree\n");
            long offset = "one\n".getBytes(StandardCharsets.UTF_8).length;

            LogContentResult first = reader.readFromOffset(path, offset, 1);

            assertEquals(offset, first.getFromOffset());
            assertEquals(List.of("two"), first.getLines());
            assertEquals("one\ntwo\n".getBytes(StandardCharsets.UTF_8).length, first.getNextOffset());
            assertTrue(first.getHasMore());

            LogContentResult second = reader.readFromOffset(path, first.getNextOffset(), 1);

            assertEquals(List.of("three"), second.getLines());
            assertEquals(Files.size(path), second.getNextOffset());
            assertFalse(second.getHasMore());
        }

        @Test
        @DisplayName("末尾未写完的半行留到写完后再返回")
        void readFromOffset_partialLastLine_returnedAfterCompleted() throws IOException {
            Path path = writeLog("one\ntwo-");

            LogContentResult first = reader.readFromOffset(path, 0, 10);

            assertEquals(List.of("one"), first.getLines());
            assertEquals(4L, first.getNextOffset());
            assertFalse(first.getHasMore());

            Files.writeString(path, "done\n", StandardCharsets.UTF_8, StandardOpenOption.APPEND);
            LogContentResult second = reader.readFromOffset(path, first.getNextOffset(), 10);

            assertEquals(List.of("two-done"), second.getLines());
        }

        @Test
        @DisplayName("单行超过读取上限时整段按一行返回，偏移继续前进")
        void readFromOffset_lineLongerThanReadLimit_advancesOffset() throws IOException {
            Path path = writeLog("a".repeat(1024 * 1024 + 10));

            LogContentResult result = reader.readFromOffset(path, 0, 10);

            assertEquals(1, result.getLines().size());
            assertEquals(result.getLines().getFirst().length(), result.getNextOffset());
            assertTrue(result.getNextOffset() > 0);
            assertTrue(result.getHasMore());
        }

        @ParameterizedTest(name = "offset={0}, limit={1}")
        @CsvSource({"-1, 10", "0, 0", "0, 2001"})
        @DisplayName("偏移量为负数或行数超出 1 到 2000 时报请求参数错误")
        void readFromOffset_invalidArguments_rejects(long offset, int limit) throws IOException {
            Path path = writeLog("one\n");

            BizException ex = assertThrows(BizException.class, () -> reader.readFromOffset(path, offset, limit));

            assertEquals(ErrorCode.BIZ_BAD_REQUEST.getCode(), ex.getCode());
        }

        @Test
        @DisplayName("文件轮转导致 offset 超过大小时从头读取")
        void readFromOffset_offsetBeyondFileSize_shouldReset() throws IOException {
            Path path = writeLog("new-line\n");

            LogContentResult result = reader.readFromOffset(path, 999L, 10);

            assertEquals(0L, result.getFromOffset());
            assertEquals(List.of("new-line"), result.getLines());
            assertFalse(result.getHasMore());
        }

        @Test
        @DisplayName("offset 等于文件大小时返回空行")
        void readFromOffset_offsetAtEnd_shouldEmpty() throws IOException {
            Path path = writeLog("one\n");
            long fileSize = Files.size(path);

            LogContentResult result = reader.readFromOffset(path, fileSize, 10);

            assertEquals(fileSize, result.getFromOffset());
            assertTrue(result.getLines().isEmpty());
            assertFalse(result.getHasMore());
        }

    }

    private Path writeLog(String content) throws IOException {
        Path path = tempDir.resolve("app.log");
        Files.writeString(path, content, StandardCharsets.UTF_8);
        return path;
    }

}