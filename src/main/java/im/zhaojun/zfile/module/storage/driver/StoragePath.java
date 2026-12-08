package im.zhaojun.zfile.module.storage.driver;

import im.zhaojun.zfile.core.util.FileUtils;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 相对存储源配置根目录的路径，以 / 开头。传给驱动前已计入用户或分享根目录。
 */
public record StoragePath(String value) {

    private static final Pattern REPEATED_SLASHES = Pattern.compile("/{2,}");

    public StoragePath {
        Objects.requireNonNull(value, "storage path");
        FileUtils.checkPathSecurity(value);
        if (value.contains("//")) {
            value = REPEATED_SLASHES.matcher(value).replaceAll("/");
        }
        if (!value.startsWith("/")) {
            value = "/" + value;
        }
    }

    public static StoragePath resolve(String accessRoot, String visiblePath) {
        Objects.requireNonNull(accessRoot, "access root");
        Objects.requireNonNull(visiblePath, "visible path");
        return new StoragePath(accessRoot + "/" + visiblePath);
    }

}