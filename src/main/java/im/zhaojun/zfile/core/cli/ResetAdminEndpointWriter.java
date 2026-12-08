package im.zhaojun.zfile.core.cli;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.RandomUtils;
import org.springframework.boot.web.server.context.WebServerInitializedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * Web 服务就绪后，将端口和本进程随机生成的 token 写入本地管理员重置入口文件。
 * 文件位置由 {@link ResetAdminEndpointPathResolver} 统一解析。
 *
 * @author zhaojun
 */
@Slf4j
@Component
public class ResetAdminEndpointWriter {

    /**
     * 当前进程启动时生成的 token，仅保存在内存，进程存活期间可重复用于验证 reset-admin 请求，重启后失效。
     */
    private volatile String token;

    /**
     * Web 服务器就绪后写入入口文件。
     *
     * @param   event
     *          Web 服务器初始化完成事件，携带实际监听端口
     */
    @EventListener(WebServerInitializedEvent.class)
    public void writeEndpoint(WebServerInitializedEvent event) {
        int port = event.getWebServer().getPort();
        this.token = HexFormat.of().formatHex(RandomUtils.secure().randomBytes(32));

        try {
            Path endpointFile = ResetAdminEndpointPathResolver.resolveEndpointFile();
            String content = "port=" + port + System.lineSeparator()
                    + "token=" + token + System.lineSeparator();
            Files.writeString(endpointFile, content, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
            restrictPermission(endpointFile);
            log.info("本地管理员重置入口已就绪: {} (port={})", endpointFile, port);
        } catch (Exception e) {
            log.warn("无法写入管理员重置入口，reset-admin 命令不可用", e);
        }
    }

    /**
     * 以常量时间比对校验 token 是否与当前进程一致。
     *
     * @param   inputToken
     *          待校验 token
     *
     * @return  是否匹配
     */
    public boolean verifyToken(String inputToken) {
        String current = this.token;
        if (current == null || current.isEmpty() || inputToken == null) {
            return false;
        }
        return MessageDigest.isEqual(
                current.getBytes(StandardCharsets.UTF_8),
                inputToken.getBytes(StandardCharsets.UTF_8));
    }

    private static void restrictPermission(Path file) {
        try {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
        } catch (UnsupportedOperationException | IOException ignored) {
            // 非 POSIX 文件系统（如 Windows）不支持权限位，忽略
        }
    }

}