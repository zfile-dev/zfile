package im.zhaojun.zfile.module.storage.model.param;

import cn.hutool.core.util.ClassUtil;
import im.zhaojun.zfile.module.storage.annotation.StorageParamItem;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;

class StorageParamItemGroupTest {

    private static final Set<String> ALLOWED_GROUPS = Set.of(
            StorageParamItem.GROUP_CONNECTION,
            StorageParamItem.GROUP_PATH,
            StorageParamItem.GROUP_PROXY,
            StorageParamItem.GROUP_NETWORK,
            StorageParamItem.GROUP_ADVANCED
    );

    @Test
    @DisplayName("存储源参数分组必须使用约定值")
    void storageParamItem_groupMustBeAllowedValue() {
        Set<Class<?>> paramClasses = ClassUtil.scanPackage(IStorageParam.class.getPackageName());

        for (Class<?> paramClass : paramClasses) {
            for (Field field : paramClass.getDeclaredFields()) {
                StorageParamItem storageParamItem = field.getAnnotation(StorageParamItem.class);
                if (storageParamItem == null) {
                    continue;
                }

                String message = paramClass.getName() + "#" + field.getName() + " 配置了非法 group: " + storageParamItem.group();
                assertTrue(ALLOWED_GROUPS.contains(storageParamItem.group()), message);
            }
        }
    }

    @Test
    @DisplayName("存储源参数二级分组必须是已定义显示名称的 key")
    void storageParamItem_subGroupMustBeAllowedValue() {
        Set<Class<?>> paramClasses = ClassUtil.scanPackage(IStorageParam.class.getPackageName());

        for (Class<?> paramClass : paramClasses) {
            for (Field field : paramClass.getDeclaredFields()) {
                StorageParamItem storageParamItem = field.getAnnotation(StorageParamItem.class);
                if (storageParamItem == null || storageParamItem.subGroup().isBlank()) {
                    continue;
                }

                String subGroupMessage = paramClass.getName() + "#" + field.getName()
                        + " 配置了非法 subGroup: " + storageParamItem.subGroup();
                assertTrue(StorageParamItem.SUB_GROUP_NAMES.containsKey(storageParamItem.subGroup()), subGroupMessage);
            }
        }
    }

}