package im.zhaojun.zfile.core.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标记需要校验 Pro 授权状态的方法。捐赠版由授权门拦截器按本注解匹配：授权态 INVALID 时拒绝，
 * FREE/VALID 放行；开源版不含该拦截器，注解仅为惰性元数据，不产生任何行为。
 *
 * @author zhaojun
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface ProLicenseGuard {

}