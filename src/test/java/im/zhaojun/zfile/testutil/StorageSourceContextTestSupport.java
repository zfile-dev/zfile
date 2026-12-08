package im.zhaojun.zfile.testutil;

import im.zhaojun.zfile.module.storage.context.StorageSourceContext;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;

/**
 * {@link StorageSourceContext} 的注册表是静态私有 Map，测试只能通过反射写入；
 * 所有测试经此类访问，字段改名时只需调整这一处。
 */
public final class StorageSourceContextTestSupport {

    private StorageSourceContextTestSupport() {
    }

    public static AutoCloseable useStorageTypes(AbstractBaseFileService<?>... services) {
        Object previous = ReflectionTestUtils.getField(StorageSourceContext.class, "storageTypeEnumFileServiceMap");
        Map<StorageTypeEnum, AbstractBaseFileService<?>> types = new java.util.HashMap<>();
        for (AbstractBaseFileService<?> service : services) {
            types.put(service.getStorageTypeEnum(), service);
        }
        ReflectionTestUtils.setField(StorageSourceContext.class, "storageTypeEnumFileServiceMap", types);
        return () -> ReflectionTestUtils.setField(StorageSourceContext.class, "storageTypeEnumFileServiceMap", previous);
    }

    public static void register(String storageKey, Integer storageId, AbstractBaseFileService<?> fileService) {
        servicesById().put(storageId, fileService);
        storageIdsByKey().put(storageKey, storageId);
    }

    public static void unregister(String storageKey, Integer storageId) {
        servicesById().remove(storageId);
        storageIdsByKey().remove(storageKey);
    }

    public static void clear() {
        servicesById().clear();
        storageIdsByKey().clear();
    }

    @SuppressWarnings("unchecked")
    private static Map<Integer, AbstractBaseFileService<?>> servicesById() {
        return (Map<Integer, AbstractBaseFileService<?>>) ReflectionTestUtils.getField(StorageSourceContext.class,
                "DRIVES_SERVICE_MAP");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Integer> storageIdsByKey() {
        return (Map<String, Integer>) ReflectionTestUtils.getField(StorageSourceContext.class, "STORAGE_KEY_ID_MAP");
    }

}