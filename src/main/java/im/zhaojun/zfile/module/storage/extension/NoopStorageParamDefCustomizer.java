package im.zhaojun.zfile.module.storage.extension;

import im.zhaojun.zfile.module.storage.enums.StorageParamItemAnnoEnum;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceParamDef;
import org.springframework.stereotype.Component;

import java.lang.reflect.Field;
import java.util.function.Predicate;

/**
 * 不补充参数定义的默认实现，没有其他 {@link StorageParamDefCustomizer} 时生效。
 *
 * @author zhaojun
 */
@Component
public class NoopStorageParamDefCustomizer implements StorageParamDefCustomizer {

    @Override
    public void customize(Field field, StorageSourceParamDef def, Predicate<StorageParamItemAnnoEnum> writable) {
    }

}