package im.zhaojun.zfile.module.storage.support;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.FileUtils;

import java.util.List;

public final class StorageMount {

    private StorageMount() {
    }

    public static String validate(String path) {
        if (path == null || path.isEmpty()) {
            return null;
        }
        if (path.equals("/")) {
            return path;
        }
        if (!path.startsWith("/") || path.length() > 512 || path.contains("\\")
                || path.chars().anyMatch(Character::isISOControl)) {
            throw new BizException(ErrorCode.BIZ_STORAGE_MOUNT_INVALID);
        }
        FileUtils.checkPathSecurity(path);
        for (String part : path.substring(1).split("/", -1)) {
            if (part.isBlank() || !part.equals(part.strip()) || part.equals(".") || part.equals("..")) {
                throw new BizException(ErrorCode.BIZ_STORAGE_MOUNT_INVALID);
            }
        }
        return path;
    }

    // 挂载点相对于访问者可见根。整目录操作也不能覆盖或移走其中的挂载点。
    public static void checkWrite(String parent, String visiblePath, List<String> mounts) {
        String prefix = parent.equals("/") ? "/" : parent + "/";
        String target = prefix + visiblePath.replace('\\', '/').replaceAll("/+", "/")
                .replaceAll("^/|/$", "");
        for (String mount : mounts) {
            if (mount.startsWith(prefix) && !mount.equals(parent)
                    && (mount.equals(target) || mount.startsWith(target + "/") || target.startsWith(mount + "/"))) {
                throw new BizException(ErrorCode.BIZ_MOUNT_PROTECTED);
            }
        }
    }

}