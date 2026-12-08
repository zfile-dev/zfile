package im.zhaojun.zfile.core.cli;

import java.net.URI;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.CodeSource;
import java.security.ProtectionDomain;

/**
 * 解析本地管理员重置入口文件 .reset-admin-endpoint 的路径。
 * 服务模式使用管理器配置的受限运行目录；直接启动时保持程序目录入口。
 *
 * @author zhaojun
 */
final class ResetAdminEndpointPathResolver {

    static final String ENDPOINT_FILE_NAME = ".reset-admin-endpoint";

    static final String ENDPOINT_PATH_PROPERTY = "zfile.reset-admin.endpoint-path";

    private ResetAdminEndpointPathResolver() {
    }

    static Path resolveEndpointFile() {
        String configured = System.getProperty(ENDPOINT_PATH_PROPERTY);
        if (configured != null) {
            return configuredEndpoint(configured);
        }
        return resolveEndpointFile(resolveProgramDirFromRuntime());
    }

    static Path resolveEndpointFile(Path programDir) {
        Path normalizedProgramDir = normalizePath(programDir);
        if (normalizedProgramDir == null) {
            throw new IllegalStateException("无法确定程序目录");
        }
        Path installDir = normalizedProgramDir.getParent();
        if (installDir != null) {
            Path serviceConfig = installDir.resolve(".zfile-service.properties");
            try {
                // 管理器按原样保存 Windows 路径，反斜杠不是 Java Properties 转义符。
                String prefix = ENDPOINT_PATH_PROPERTY + "=";
                for (String line : Files.readAllLines(serviceConfig, StandardCharsets.UTF_8)) {
                    if (line.trim().startsWith(prefix)) {
                        return configuredEndpoint(line.trim().substring(prefix.length()).trim());
                    }
                }
            } catch (NoSuchFileException ignored) {
                // 直接启动的安装包没有服务路径配置。
            } catch (IOException e) {
                throw new IllegalStateException("读取服务路径配置失败: " + serviceConfig, e);
            }
        }
        return normalizedProgramDir.resolve(ENDPOINT_FILE_NAME);
    }

    private static Path configuredEndpoint(String configured) {
        if (configured.isBlank()) {
            throw new IllegalArgumentException("管理员重置入口路径不能为空");
        }
        Path path = Paths.get(configured);
        if (!path.isAbsolute()) {
            throw new IllegalArgumentException("管理员重置入口路径必须为绝对路径: " + configured);
        }
        return path.normalize();
    }

    static Path resolveProgramDirFromRuntime() {
        return resolveProgramDirFromRuntime(
                programDirFromProtectionDomain(), currentCommandPath());
    }

    static Path resolveProgramDirFromRuntime(Path codeSourceDir, String command) {
        codeSourceDir = normalizePath(codeSourceDir);
        if (codeSourceDir != null) {
            return codeSourceDir;
        }
        return nativeExecutableDir(command);
    }

    private static Path programDirFromProtectionDomain() {
        try {
            ProtectionDomain protectionDomain = ResetAdminEndpointPathResolver.class.getProtectionDomain();
            if (protectionDomain == null) {
                return null;
            }

            CodeSource codeSource = protectionDomain.getCodeSource();
            if (codeSource == null || codeSource.getLocation() == null) {
                return null;
            }

            URI location = codeSource.getLocation().toURI();
            if (!"file".equalsIgnoreCase(location.getScheme())) {
                return null;
            }

            Path codeSourcePath = Paths.get(location).toAbsolutePath().normalize();
            if (Files.isDirectory(codeSourcePath)) {
                return codeSourcePath;
            }
            return codeSourcePath.getParent();
        } catch (Exception ignored) {
            return null;
        }
    }

    private static Path nativeExecutableDir(String command) {
        try {
            if (isBlank(command)) {
                return null;
            }

            Path commandPath = Paths.get(command).toAbsolutePath().normalize();
            if (Files.isDirectory(commandPath)) {
                return commandPath;
            }
            return commandPath.getParent();
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String currentCommandPath() {
        try {
            return ProcessHandle.current().info().command().orElse(null);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static Path normalizePath(Path path) {
        try {
            if (path == null) {
                return null;
            }
            return path.toAbsolutePath().normalize();
        } catch (Exception ignored) {
            return null;
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

}