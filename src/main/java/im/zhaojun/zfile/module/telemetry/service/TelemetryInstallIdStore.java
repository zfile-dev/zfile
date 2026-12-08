package im.zhaojun.zfile.module.telemetry.service;

import im.zhaojun.zfile.core.util.DataDirectoryUtils;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.UUID;

/**
 * 匿名安装标识存取器：随机 UUID 持久化保存，读写失败时本次进程使用内存中的临时标识。
 *
 * @author zhaojun
 */
@Component
public class TelemetryInstallIdStore {

    private static final String FILE_NAME = ".telemetry-install-id";

    @Value("${zfile.db.path:}")
    private String dbPath;

    private String installId;

    /**
     * 初始化匿名安装标识。
     */
    @PostConstruct
    public void init() {
        installId = loadOrCreate(DataDirectoryUtils.resolve(dbPath).resolve(FILE_NAME));
    }

    /**
     * 获取匿名安装标识。
     *
     * @return  随机安装标识
     */
    public String getInstallId() {
        return installId;
    }

    String loadOrCreate(Path file) {
        try {
            if (Files.isRegularFile(file)) {
                String existing = Files.readString(file, StandardCharsets.UTF_8).trim();
                if (isUuid(existing)) {
                    return existing;
                }
            }

            Files.createDirectories(file.getParent());
            String generated = UUID.randomUUID().toString();
            try {
                Files.writeString(file, generated, StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
                return generated;
            } catch (java.nio.file.FileAlreadyExistsException ignored) {
                String existing = Files.readString(file, StandardCharsets.UTF_8).trim();
                if (isUuid(existing)) {
                    return existing;
                }
                Files.writeString(file, generated, StandardCharsets.UTF_8,
                        StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
                return generated;
            }
        } catch (Exception ignored) {
            return UUID.randomUUID().toString();
        }
    }

    private boolean isUuid(String value) {
        try {
            UUID.fromString(value);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

}