package im.zhaojun.zfile.module.storage.tus;

import im.zhaojun.zfile.module.storage.model.result.TusStorageStatusResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link TusStorageInspector} 缓存目录检查测试。
 *
 * @author zhaojun
 */
@DisplayName("TusStorageInspector 缓存目录检查测试")
class TusStorageInspectorTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("可写目录应创建 tus 子目录并返回剩余空间，且不遗留探测文件")
    void inspect_writablePath_shouldCreateSubDirectoriesWithoutProbeFiles() throws IOException {
        Path storagePath = tempDir.resolve("tus");

        TusStorageStatusResult status = TusStorageInspector.inspect(storagePath.toString());

        assertTrue(status.available());
        assertFalse(status.usingDefault());
        assertEquals(storagePath.toAbsolutePath().normalize().toString(), status.storagePath());
        assertNull(status.reason());
        assertNotNull(status.usableSpace());
        for (String subDirectory : new String[]{"uploads", "locks"}) {
            Path directory = storagePath.resolve(subDirectory);
            assertTrue(Files.isDirectory(directory));
            try (Stream<Path> files = Files.list(directory)) {
                assertEquals(0, files.count());
            }
        }
    }

    @Test
    @DisplayName("未配置路径时应检查默认目录并标记为默认")
    void inspect_blankPath_shouldInspectDefaultPath() {
        TusStorageStatusResult status = TusStorageInspector.inspect(" ");

        assertTrue(status.usingDefault());
        assertEquals(Path.of(status.defaultStoragePath()).toAbsolutePath().normalize().toString(),
                status.storagePath());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "uploads", "locks"})
    @DisplayName("缓存目录或 tus 子目录被同名文件占用时应判定不可用并给出位置")
    void inspect_blockedDirectory_shouldBeUnavailable(String blockedSubDirectory) throws IOException {
        Path storagePath = tempDir.resolve("tus");
        Path blockedPath = storagePath.resolve(blockedSubDirectory);
        Files.createDirectories(blockedPath.getParent());
        Files.writeString(blockedPath, "occupied");

        TusStorageStatusResult status = TusStorageInspector.inspect(storagePath.toString());

        assertFalse(status.available());
        assertNull(status.usableSpace());
        assertTrue(status.reason().contains(blockedPath.toString()), status.reason());
    }

}