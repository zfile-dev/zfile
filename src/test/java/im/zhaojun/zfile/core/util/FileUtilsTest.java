package im.zhaojun.zfile.core.util;

import im.zhaojun.zfile.core.exception.biz.FilePathSecurityBizException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * FileUtils 工具类测试
 *
 * @author zhaojun
 */
@DisplayName("FileUtils 工具类测试")
class FileUtilsTest {

    @Nested
    @DisplayName("getName 方法测试")
    class GetNameTest {

        @Test
        @DisplayName("获取文件名 - 正常路径")
        void getName_normalPath() {
            assertEquals("file.txt", FileUtils.getName("/folder1/folder2/file.txt"));
            assertEquals("file.txt", FileUtils.getName("folder1/file.txt"));
        }

        @Test
        @DisplayName("获取文件名 - 只有文件名")
        void getName_onlyFileName() {
            assertEquals("file.txt", FileUtils.getName("file.txt"));
        }

        @Test
        @DisplayName("获取文件名 - 路径以斜杠结尾")
        void getName_endWithSlash() {
            assertEquals("", FileUtils.getName("/folder1/folder2/"));
        }

        @Test
        @DisplayName("获取文件名 - 空值处理")
        void getName_nullValue() {
            assertNull(FileUtils.getName(null));
        }

        @Test
        @DisplayName("获取文件名 - 根路径")
        void getName_rootPath() {
            assertEquals("", FileUtils.getName("/"));
        }

    }

    @Nested
    @DisplayName("getParentPath 方法测试")
    class GetParentPathTest {

        @Test
        @DisplayName("获取父路径 - 正常路径")
        void getParentPath_normalPath() {
            assertEquals("/folder1/folder2", FileUtils.getParentPath("/folder1/folder2/file.txt"));
            assertEquals("/folder1", FileUtils.getParentPath("/folder1/folder2"));
        }

        @Test
        @DisplayName("获取父路径 - 路径以斜杠结尾")
        void getParentPath_endWithSlash() {
            assertEquals("/folder1", FileUtils.getParentPath("/folder1/folder2/"));
        }

        @Test
        @DisplayName("获取父路径 - 根目录下的文件")
        void getParentPath_rootFile() {
            assertEquals("/", FileUtils.getParentPath("/file.txt"));
        }

        @Test
        @DisplayName("获取父路径 - 根路径")
        void getParentPath_rootPath() {
            assertEquals("/", FileUtils.getParentPath("/"));
        }

    }

    @Nested
    @DisplayName("getExtension 方法测试")
    class GetExtensionTest {

        @Test
        @DisplayName("获取扩展名 - 正常文件名")
        void getExtension_normalFileName() {
            assertEquals("txt", FileUtils.getExtension("file.txt"));
            assertEquals("jpg", FileUtils.getExtension("image.jpg"));
            // 实际实现只返回最后一个点后的扩展名
            assertEquals("gz", FileUtils.getExtension("archive.tar.gz"));
        }

        @Test
        @DisplayName("获取扩展名 - 带路径")
        void getExtension_withPath() {
            assertEquals("txt", FileUtils.getExtension("/folder1/folder2/file.txt"));
        }

        @Test
        @DisplayName("获取扩展名 - 无扩展名")
        void getExtension_noExtension() {
            assertEquals("", FileUtils.getExtension("filename"));
            assertEquals("", FileUtils.getExtension("filename."));
        }

        @Test
        @DisplayName("获取扩展名 - 隐藏文件（点在开头）")
        void getExtension_hiddenFile() {
            // .gitignore 的点在位置0，实现要求 i > 0，所以返回空字符串
            assertEquals("", FileUtils.getExtension(".gitignore"));
            // 带正常扩展名的隐藏文件
            assertEquals("txt", FileUtils.getExtension(".hidden.txt"));
        }

        @Test
        @DisplayName("获取扩展名 - 空值处理")
        void getExtension_nullValue() {
            assertNull(FileUtils.getExtension(null));
        }

        @Test
        @DisplayName("获取扩展名 - 点在开头")
        void getExtension_dotAtStart() {
            assertEquals("", FileUtils.getExtension("."));
        }

    }

    @Nested
    @DisplayName("assertPathWithinBase 方法测试")
    class AssertPathWithinBaseTest {

        @TempDir
        private Path baseDir;

        @TempDir
        private Path outsideDir;

        @Test
        @DisplayName("基路径内的文件、基路径本身与不存在的目标应通过")
        void assertPathWithinBase_insideTarget_shouldPass() throws IOException {
            String canonicalBase = baseDir.toFile().getCanonicalPath();
            Files.writeString(baseDir.resolve("a.txt"), "hello");

            assertDoesNotThrow(() -> FileUtils.assertPathWithinBase(canonicalBase, baseDir.resolve("a.txt").toFile()));
            assertDoesNotThrow(() -> FileUtils.assertPathWithinBase(canonicalBase, baseDir.toFile()));
            assertDoesNotThrow(() -> FileUtils.assertPathWithinBase(canonicalBase, baseDir.resolve("missing/new.txt").toFile()));
        }

        @Test
        @DisplayName("越出基路径或前缀相似的兄弟目录应拒绝")
        void assertPathWithinBase_outsideOrSiblingPrefix_shouldThrow() throws IOException {
            Files.createDirectories(baseDir.resolve("data"));
            Files.createDirectories(baseDir.resolve("data2"));
            String canonicalBase = baseDir.resolve("data").toFile().getCanonicalPath();

            assertThrows(FilePathSecurityBizException.class,
                    () -> FileUtils.assertPathWithinBase(canonicalBase, outsideDir.toFile()));
            assertThrows(FilePathSecurityBizException.class,
                    () -> FileUtils.assertPathWithinBase(canonicalBase, baseDir.resolve("data2").toFile()));
        }

        @Test
        @DisplayName("符号链接按解析后的真实路径判定: 指向外部拒绝, 指向根内放行")
        void assertPathWithinBase_symlink_shouldResolveBeforeCompare() throws IOException {
            Files.createDirectories(baseDir.resolve("real"));
            Files.writeString(outsideDir.resolve("secret.txt"), "secret");
            Path escapeLink = baseDir.resolve("escape");
            Path innerLink = baseDir.resolve("inner-link");
            Files.createSymbolicLink(escapeLink, outsideDir);
            Files.createSymbolicLink(innerLink, baseDir.resolve("real"));
            String canonicalBase = baseDir.toFile().getCanonicalPath();

            assertThrows(FilePathSecurityBizException.class,
                    () -> FileUtils.assertPathWithinBase(canonicalBase, escapeLink.resolve("secret.txt").toFile()));
            assertDoesNotThrow(() -> FileUtils.assertPathWithinBase(canonicalBase, innerLink.toFile()));
        }

    }

}