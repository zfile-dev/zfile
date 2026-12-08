package im.zhaojun.zfile.core.cli;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link VersionCli} 单元测试.
 *
 * @author zhaojun
 */
@DisplayName("VersionCli")
class VersionCliTest {

    @Nested
    @DisplayName("版本命令识别")
    class VersionCommandTest {

        @Test
        @DisplayName("支持三种版本查询参数")
        void isVersionCommand_supportedArguments_returnsTrue() {
            assertTrue(VersionCli.isVersionCommand("version"));
            assertTrue(VersionCli.isVersionCommand("--version"));
            assertTrue(VersionCli.isVersionCommand("-v"));
        }

        @Test
        @DisplayName("普通启动参数不识别为版本查询")
        void isVersionCommand_normalArgument_returnsFalse() {
            assertFalse(VersionCli.isVersionCommand("--server.port=8080"));
        }

    }

    @Nested
    @DisplayName("当前版本读取")
    class CurrentVersionTest {

        // 构建信息缺失时 VersionCli 以 unknown 占位，因此只校验格式而不依赖具体构建值。
        private static final String VERSION_PATTERN = "(?:\\d+\\.\\d+\\.\\d+(?:-[0-9A-Za-z.-]+)?|unknown)";

        @Test
        @DisplayName("版本号为语义化版本或 unknown")
        void currentVersion_returnsVersionOrUnknown() {
            assertTrue(VersionCli.currentVersion().matches(VERSION_PATTERN));
        }

        @Test
        @DisplayName("默认模式仍只输出单行版本号")
        void run_default_outputsVersionOnly() {
            String output = captureOutput(() -> VersionCli.run("--version"));

            assertEquals(VersionCli.currentVersion() + "\n", output);
        }

        @Test
        @DisplayName("详细模式输出版本、Git 短提交号和构建时间")
        void run_details_outputsBuildInformation() {
            String details = captureOutput(() -> VersionCli.run("--version", "--details"));

            assertTrue(details.matches("(?s)version=" + Pattern.quote(VersionCli.currentVersion()) + "\\R"
                    + "gitCommitId=(?:[0-9a-f]+|unknown)\\R"
                    + "buildTime=(?:\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}|unknown)\\R"), details);
        }

        private String captureOutput(Runnable action) {
            PrintStream originalOut = System.out;
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            try {
                System.setOut(new PrintStream(output, true, StandardCharsets.UTF_8));
                action.run();
            } finally {
                System.setOut(originalOut);
            }
            return output.toString(StandardCharsets.UTF_8);
        }

    }

}