package im.zhaojun.zfile.core.util;

import org.springframework.lang.Nullable;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * ZFile 数据目录解析工具类。
 *
 * @author zhaojun
 */
public final class DataDirectoryUtils {

    private static final String DEFAULT_DIRECTORY_NAME = ".zfile-v4";

    private DataDirectoryUtils() {
    }

    /**
     * 由 {@code zfile.db.path} 推导数据目录。该配置指向数据库文件（默认 {@code ~/.zfile-v4/db/zfile}），数据目录为其上两级；
     * 未配置、无法解析或不足两级上级目录时使用用户目录下的 {@code .zfile-v4}，取不到用户目录时使用工作目录下的
     * {@code .zfile-v4}。
     *
     * @param   dbPath
     *          {@code zfile.db.path} 配置值
     *
     * @return  规范化后的数据目录绝对路径
     */
    public static Path resolve(@Nullable String dbPath) {
        if (StringUtils.isNotBlank(dbPath)) {
            try {
                Path databaseDirectory = Paths.get(dbPath.trim()).toAbsolutePath().normalize().getParent();
                if (databaseDirectory != null && databaseDirectory.getParent() != null) {
                    return databaseDirectory.getParent();
                }
            } catch (InvalidPathException ignored) {
                // 配置路径无法解析时使用默认数据目录。
            }
        }

        String userHome = System.getProperty("user.home");
        Path dataDirectory = StringUtils.isBlank(userHome)
                ? Paths.get(DEFAULT_DIRECTORY_NAME)
                : Paths.get(userHome, DEFAULT_DIRECTORY_NAME);
        return dataDirectory.toAbsolutePath().normalize();
    }

}