package im.zhaojun.zfile.core.util.container;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 目录大小计算器测试.
 *
 * <p>覆盖精确字节统计、递归子目录累加、可读格式化、路径缺失 / 空入参的留空降级，
 * 以及 30s TTL 缓存命中后不再随磁盘变化重算。
 *
 * @author zhaojun
 */
@DisplayName("DirSizeCalculator 目录大小计算器测试")
class DirSizeCalculatorTest {

    @TempDir
    private Path tempDir;

    private DirSizeCalculator calculator;

    @BeforeEach
    void setUp() {
        calculator = new DirSizeCalculator();
    }

    /**
     * 工具：在指定目录写入一个内容长度精确为 byteCount 的文件.
     *
     * @param   dir
     *          目标目录
     * @param   fileName
     *          文件名
     * @param   byteCount
     *          写入字节数
     */
    private void writeFile(Path dir, String fileName, int byteCount) throws Exception {
        byte[] content = new byte[byteCount];
        // 填充 ASCII 字符，确保 UTF-8 编码下字节数与数组长度一致
        java.util.Arrays.fill(content, (byte) 'a');
        Files.write(dir.resolve(fileName), content);
    }

    @Nested
    @DisplayName("字节统计")
    class SizeBytesTest {

        @Test
        @DisplayName("单层目录多文件 → 返回精确字节总和")
        void sizeBytes_flatDir_exactSum() throws Exception {
            writeFile(tempDir, "a.txt", 100);
            writeFile(tempDir, "b.txt", 412);

            Long size = calculator.sizeBytes("log", tempDir.toString());

            assertThat(size).isEqualTo(512L);
        }

        @Test
        @DisplayName("递归子目录 → 字节总和包含子目录文件")
        void sizeBytes_nestedDir_recursiveSum() throws Exception {
            writeFile(tempDir, "root.txt", 1024);
            Path sub = Files.createDirectory(tempDir.resolve("sub"));
            writeFile(sub, "nested.txt", 512);

            Long size = calculator.sizeBytes("db", tempDir.toString());

            assertThat(size).isEqualTo(1536L);
        }

        @Test
        @DisplayName("空目录 → 返回 0 字节")
        void sizeBytes_emptyDir_zero() throws Exception {
            Long size = calculator.sizeBytes("log", tempDir.toString());

            assertThat(size).isEqualTo(0L);
        }

        @Test
        @DisplayName("路径不存在 → 返回 null（留空降级，不抛异常）")
        void sizeBytes_nonExistentPath_null() {
            Long size = calculator.sizeBytes("db", "/path/does/not/exist/zfile-dir-size-test");

            assertThat(size).isNull();
        }

        @Test
        @DisplayName("空字符串 / null 路径 → 返回 null")
        void sizeBytes_blankPath_null() {
            assertThat(calculator.sizeBytes("db", null)).isNull();
            assertThat(calculator.sizeBytes("db", "")).isNull();
            assertThat(calculator.sizeBytes("db", "   ")).isNull();
        }

        @Test
        @DisplayName("命中 30s TTL 缓存后，磁盘新增文件仍返回首次计算值")
        void sizeBytes_cacheHit_returnsFirstResult() throws Exception {
            writeFile(tempDir, "first.txt", 256);
            Long first = calculator.sizeBytes("log", tempDir.toString());
            assertThat(first).isEqualTo(256L);

            // 缓存命中期内追加文件，结果不应变化（证明走了缓存而非重新 walk）
            writeFile(tempDir, "second.txt", 1024);
            Long cached = calculator.sizeBytes("log", tempDir.toString());

            assertThat(cached).isEqualTo(256L);
        }

    }

    @Nested
    @DisplayName("可读格式化")
    class ReadableTest {

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {
                "0|0",
                "512|512 B",
                "1024|1 KB",
                "1536|1.5 KB",
                "1048576|1 MB",
                "10485760|10 MB"
        })
        @DisplayName("字节数 → 可读字符串")
        void readable_formatsBytes(long bytes, String expected) {
            assertThat(calculator.readable(bytes)).isEqualTo(expected);
        }

        @Test
        @DisplayName("null 入参 → null")
        void readable_null() {
            assertThat(calculator.readable(null)).isNull();
        }

    }

}