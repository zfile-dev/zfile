package im.zhaojun.zfile.module.telemetry.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

@DisplayName("匿名安装标识存储")
class TelemetryInstallIdStoreTest {

    @TempDir
    Path tempDir;

    @Nested
    @DisplayName("读取与创建")
    class LoadOrCreateTests {

        @Test
        @DisplayName("首次创建后重复读取保持不变")
        void loadOrCreate_firstCreateThenReuse() {
            TelemetryInstallIdStore store = new TelemetryInstallIdStore();
            Path file = tempDir.resolve(".telemetry-install-id");

            String first = store.loadOrCreate(file);
            String second = store.loadOrCreate(file);

            assertEquals(UUID.fromString(first).toString(), first);
            assertEquals(first, second);
        }

        @Test
        @DisplayName("非法文件内容会重新生成")
        void loadOrCreate_invalidContentRegenerates() throws Exception {
            TelemetryInstallIdStore store = new TelemetryInstallIdStore();
            Path file = tempDir.resolve(".telemetry-install-id");
            Files.writeString(file, "invalid");

            String result = store.loadOrCreate(file);

            assertNotEquals("invalid", result);
            assertEquals(UUID.fromString(result).toString(), result);
        }

    }

}