package im.zhaojun.zfile.core.cli;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 本地管理员重置入口路径解析测试。
 *
 * @author zhaojun
 */
@DisplayName("ResetAdminEndpointPathResolver")
class ResetAdminEndpointPathResolverTest {

    @TempDir
    private Path tempDir;

    @Nested
    @DisplayName("resolveProgramDirFromRuntime")
    class ResolveProgramDirFromRuntimeTest {

        @Test
        @DisplayName("代码源目录优先于 native 命令路径")
        void resolveProgramDirFromRuntime_codeSourcePreferred() throws IOException {
            Path codeSourceDir = tempDir.resolve("classes");
            Path nativeDir = tempDir.resolve("native");
            Files.createDirectories(codeSourceDir);
            Files.createDirectories(nativeDir);

            Path programDir = ResetAdminEndpointPathResolver.resolveProgramDirFromRuntime(
                    codeSourceDir, nativeDir.resolve("zfile").toString());

            assertEquals(codeSourceDir, programDir);
        }

        @Test
        @DisplayName("代码源不可用时使用 native 可执行文件目录")
        void resolveProgramDirFromRuntime_codeSourceUnavailableUsesNativeCommand() throws IOException {
            Path nativeDir = tempDir.resolve("native");
            Files.createDirectories(nativeDir);

            Path programDir = ResetAdminEndpointPathResolver.resolveProgramDirFromRuntime(
                    null, nativeDir.resolve("zfile").toString());

            assertEquals(nativeDir, programDir);
        }

        @Test
        @DisplayName("代码源和 native 命令路径都不可用时返回空")
        void resolveProgramDirFromRuntime_noUsableSource() {
            Path programDir = ResetAdminEndpointPathResolver.resolveProgramDirFromRuntime(null, " ");

            assertNull(programDir);
        }

    }

    @Nested
    @DisplayName("resolveEndpointFile")
    class ResolveEndpointFileTest {

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("入口文件固定位于程序目录，目录缺失时也不选择其他路径")
        void resolveEndpointFile_programDir_returnsEndpointFile(boolean programDirExists) throws IOException {
            Path programDir = tempDir.resolve("program");
            if (programDirExists) {
                Files.createDirectory(programDir);
            }

            Path endpointFile = ResetAdminEndpointPathResolver.resolveEndpointFile(programDir);

            assertEquals(programDir.resolve(".reset-admin-endpoint"), endpointFile);
        }

        @Test
        @DisplayName("无法确定程序目录时直接报错")
        void resolveEndpointFile_noProgramDir_throwsException() {
            IllegalStateException exception = assertThrows(IllegalStateException.class,
                    () -> ResetAdminEndpointPathResolver.resolveEndpointFile(null));

            assertEquals("无法确定程序目录", exception.getMessage());
        }

        @Test
        @DisplayName("服务模式的直接救援命令读取同一受限运行目录")
        void resolveEndpointFile_serviceConfig_usesRuntimeFile() throws IOException {
            Path installDir = Files.createDirectory(tempDir.resolve("install"));
            Path programDir = Files.createDirectory(installDir.resolve("zfile"));
            Path endpoint = tempDir.resolve("logs/.zfile-service/.reset-admin-endpoint");
            Files.writeString(installDir.resolve(".zfile-service.properties"),
                    "zfile.log.path=C:\\users\\logs\n"
                            + "zfile.reset-admin.endpoint-path=" + endpoint.toString().replace('\\', '/') + "\n");

            assertEquals(endpoint, ResetAdminEndpointPathResolver.resolveEndpointFile(programDir));
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "relative/endpoint"})
        @DisplayName("显式无效的服务入口路径报错")
        void resolveEndpointFile_invalidConfiguredPath_rejected(String configured) throws IOException {
            Path programDir = Files.createDirectory(tempDir.resolve("zfile"));
            Files.writeString(tempDir.resolve(".zfile-service.properties"),
                    "zfile.reset-admin.endpoint-path=" + configured + "\n");

            assertThrows(IllegalArgumentException.class,
                    () -> ResetAdminEndpointPathResolver.resolveEndpointFile(programDir));
        }

        @Test
        @DisplayName("已有服务只有数据库与日志配置时保持程序目录入口")
        void resolveEndpointFile_existingServiceConfig_keepsProgramFile() throws IOException {
            Path programDir = Files.createDirectory(tempDir.resolve("zfile"));
            Files.writeString(tempDir.resolve(".zfile-service.properties"), "zfile.log.path=C:\\users\\logs\n");

            assertEquals(programDir.resolve(".reset-admin-endpoint"),
                    ResetAdminEndpointPathResolver.resolveEndpointFile(programDir));
        }

    }

}