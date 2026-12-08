package im.zhaojun.zfile.module.storage.tus;

import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.module.storage.model.result.TusStorageStatusResult;

import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

/**
 * tus 上传缓存目录检查.
 *
 * <p>以当前进程的运行账户在 tus 实际写入的每个子目录中创建并删除探测文件。只检查缓存根目录不够：
 * 根目录可写时，子目录仍可能已由其他账户创建而无法写入。</p>
 *
 * @author zhaojun
 */
public final class TusStorageInspector {

    /**
     * tus-java-server 的 DiskStorageService 和 DiskLockingService 在缓存目录下分别使用的子目录.
     */
    private static final List<String> STORAGE_SUB_DIRECTORIES = List.of("uploads", "locks");

    private static final String PROBE_FILE_PREFIX = ".zfile-probe-";

    private TusStorageInspector() {
    }

    /**
     * 检查缓存目录能否被当前运行账户写入，必要时创建 tus 使用的子目录.
     *
     * @param   storagePath
     *          系统配置中的缓存路径，为空时检查默认缓存目录
     * @return  缓存目录状态
     */
    public static TusStorageStatusResult inspect(String storagePath) {
        String defaultStoragePath = TusUploadServiceManager.resolveStoragePath(null);
        boolean usingDefault = StringUtils.isBlank(storagePath);
        String runAsUser = System.getProperty("user.name");
        String displayPath = TusUploadServiceManager.resolveStoragePath(storagePath);
        try {
            Path root = Paths.get(displayPath).toAbsolutePath().normalize();
            displayPath = root.toString();
            for (String subDirectory : STORAGE_SUB_DIRECTORIES) {
                probeWritable(root.resolve(subDirectory));
            }
            long usableSpace = Files.getFileStore(root).getUsableSpace();
            return new TusStorageStatusResult(displayPath, defaultStoragePath, usingDefault, runAsUser,
                    true, null, usableSpace);
        } catch (InvalidPathException | IOException e) {
            return new TusStorageStatusResult(displayPath, defaultStoragePath, usingDefault, runAsUser,
                    false, describeFailure(e), null);
        }
    }

    private static void probeWritable(Path directory) throws IOException {
        Files.createDirectories(directory);
        Path probeFile = Files.createTempFile(directory, PROBE_FILE_PREFIX, ".tmp");
        Files.deleteIfExists(probeFile);
    }

    private static String describeFailure(Exception e) {
        if (e instanceof InvalidPathException) {
            return "路径格式无效: " + e.getMessage();
        }
        if (e instanceof AccessDeniedException accessDeniedException) {
            return "当前运行账户无权写入 " + accessDeniedException.getFile();
        }
        if (e instanceof FileAlreadyExistsException fileAlreadyExistsException) {
            // Windows 上运行账户无权访问已存在的目录时，Files.createDirectories 同样抛出此异常。
            return fileAlreadyExistsException.getFile() + " 已存在，但当前运行账户无法将其作为目录访问（可能是同名文件或没有访问权限）";
        }
        if (e instanceof NoSuchFileException noSuchFileException) {
            return "路径不存在: " + noSuchFileException.getFile();
        }
        if (e instanceof FileSystemException fileSystemException && fileSystemException.getReason() != null) {
            return fileSystemException.getFile() + ": " + fileSystemException.getReason();
        }
        return e.getClass().getSimpleName() + ": " + e.getMessage();
    }

}