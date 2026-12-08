package im.zhaojun.zfile.module.log.service;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.log.model.LogFileDescriptor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * 日志文件服务，提供日志文件列表与路径解析
 *
 * @author zhaojun
 */
@Slf4j
@Service
public class LogFileService {

    /**
     * 允许访问的日志文件白名单
     */
    private static final List<String> ALLOWED_FILES = List.of(
            "zfile.log",
            "zfile-error.log"
    );

    private final String logPath;

    public LogFileService(@Value("${zfile.log.path}") String logPath) {
        this.logPath = logPath;
    }

    /**
     * 获取所有可用的日志文件列表
     *
     * @return  日志文件描述列表
     */
    public List<LogFileDescriptor> listFiles() {
        List<LogFileDescriptor> result = new ArrayList<>();
        Path baseDir = Paths.get(logPath);

        for (String fileKey : ALLOWED_FILES) {
            Path filePath = baseDir.resolve(fileKey);
            if (Files.exists(filePath) && Files.isRegularFile(filePath)) {
                LogFileDescriptor descriptor = new LogFileDescriptor();
                descriptor.setFileKey(fileKey);
                descriptor.setFileName(fileKey);
                try {
                    descriptor.setSizeBytes(Files.size(filePath));
                    descriptor.setLastModified(Files.getLastModifiedTime(filePath).toMillis());
                } catch (IOException e) {
                    log.warn("获取日志文件信息失败: {}", fileKey, e);
                    descriptor.setSizeBytes(0L);
                    descriptor.setLastModified(0L);
                }
                result.add(descriptor);
            }
        }
        return result;
    }

    /**
     * 解析 fileKey 为实际文件路径，确保安全性
     *
     * @param   fileKey
     *          文件标识
     *
     * @return  文件路径
     */
    public Path resolve(String fileKey) {
        if (!ALLOWED_FILES.contains(fileKey)) {
            throw new BizException(ErrorCode.BIZ_LOG_FILE_INVALID);
        }

        Path baseDir = Paths.get(logPath).toAbsolutePath().normalize();
        Path candidate = baseDir.resolve(fileKey).normalize();

        // 防止路径穿越
        if (!candidate.startsWith(baseDir)) {
            throw new BizException(ErrorCode.BIZ_ILLEGAL_PATH_ACCESS);
        }

        if (!Files.exists(candidate)) {
            throw new BizException(ErrorCode.BIZ_LOG_FILE_NOT_EXIST);
        }

        return candidate;
    }

}