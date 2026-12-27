package im.zhaojun.zfile.module.storage.context;

import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** 一次文件操作内，旧 Service 与驱动适配层对同一用户和存储源共用首次解析的授权根。 */
public final class StorageAccessScope implements AutoCloseable {

    private static final ThreadLocal<StorageAccessScope> CURRENT = new ThreadLocal<>();

    private List<String> mountPaths;

    private static final StorageAccessScope NESTED = new StorageAccessScope(null);

    private final Map<UserStorage, String> ownedRoots;

    private StorageAccessScope(Map<UserStorage, String> ownedRoots) {
        this.ownedRoots = ownedRoots;
    }

    public static StorageAccessScope open() {
        if (CURRENT.get() != null) {
            return NESTED;
        }
        StorageAccessScope scope = new StorageAccessScope(new HashMap<>());
        CURRENT.set(scope);
        return scope;
    }

    public static String userRoot(AbstractBaseFileService<?> service, Integer userId, Supplier<String> resolve) {
        StorageAccessScope scope = CURRENT.get();
        return scope == null ? resolve.get() : scope.ownedRoots.computeIfAbsent(new UserStorage(service, userId), key -> resolve.get());
    }

    /** 批量移动的每个源和目标共用一次挂载查询，下一次操作重新读取。 */
    public static List<String> mountPaths(Supplier<List<String>> resolve) {
        StorageAccessScope scope = CURRENT.get();
        if (scope == null) {
            return resolve.get();
        }
        if (scope.mountPaths == null) {
            scope.mountPaths = resolve.get();
        }
        return scope.mountPaths;
    }

    @Override
    public void close() {
        if (CURRENT.get() == this) {
            CURRENT.remove();
        }
    }

    private record UserStorage(AbstractBaseFileService<?> service, Integer userId) {

    }

}