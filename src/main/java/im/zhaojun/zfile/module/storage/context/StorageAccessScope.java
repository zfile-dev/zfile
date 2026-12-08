package im.zhaojun.zfile.module.storage.context;

import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/** 一次文件操作内，旧 Service 与驱动适配层对同一用户和存储源共用首次解析的授权根。 */
public final class StorageAccessScope implements AutoCloseable {

    private static final ThreadLocal<Map<UserStorage, String>> ROOTS = new ThreadLocal<>();

    private static final StorageAccessScope NESTED = new StorageAccessScope(null);

    private final Map<UserStorage, String> ownedRoots;

    private StorageAccessScope(Map<UserStorage, String> ownedRoots) {
        this.ownedRoots = ownedRoots;
    }

    public static StorageAccessScope open() {
        if (ROOTS.get() != null) {
            return NESTED;
        }
        Map<UserStorage, String> roots = new HashMap<>();
        ROOTS.set(roots);
        return new StorageAccessScope(roots);
    }

    public static String userRoot(AbstractBaseFileService<?> service, Integer userId, Supplier<String> resolve) {
        Map<UserStorage, String> roots = ROOTS.get();
        return roots == null ? resolve.get() : roots.computeIfAbsent(new UserStorage(service, userId), key -> resolve.get());
    }

    @Override
    public void close() {
        if (ownedRoots != null && ROOTS.get() == ownedRoots) {
            ROOTS.remove();
        }
    }

    private record UserStorage(AbstractBaseFileService<?> service, Integer userId) {

    }

}