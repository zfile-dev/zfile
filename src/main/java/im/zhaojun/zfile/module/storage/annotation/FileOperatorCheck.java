package im.zhaojun.zfile.module.storage.annotation;

import im.zhaojun.zfile.module.storage.model.enums.FileOperatorTypeEnum;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标记存储源读写方法，由权限拦截器在调用前按 value 指定的操作类型校验权限。
 *
 * @author zhaojun
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface FileOperatorCheck {

    /**
     * 该方法对应的文件操作类型。
     *
     * @return  文件操作类型
     */
    FileOperatorTypeEnum value();

}