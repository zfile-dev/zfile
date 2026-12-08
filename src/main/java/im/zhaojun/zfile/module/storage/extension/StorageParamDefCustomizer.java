package im.zhaojun.zfile.module.storage.extension;

import im.zhaojun.zfile.module.storage.enums.StorageParamItemAnnoEnum;
import im.zhaojun.zfile.module.storage.model.bo.StorageSourceParamDef;

import java.lang.reflect.Field;
import java.util.function.Predicate;

/**
 * 补充存储源参数定义。参数类及其父类的同名字段会依次调用，子类字段用 onlyOverwrite 声明只覆盖的属性，
 * 其余属性保持父类字段写入的值。
 *
 * @author zhaojun
 */
public interface StorageParamDefCustomizer {

    /**
     * 补充一个参数字段的定义。
     *
     * @param   field
     *          声明该参数的字段
     * @param   def
     *          参数定义
     * @param   writable
     *          当前字段允许写入的属性
     */
    void customize(Field field, StorageSourceParamDef def, Predicate<StorageParamItemAnnoEnum> writable);

}