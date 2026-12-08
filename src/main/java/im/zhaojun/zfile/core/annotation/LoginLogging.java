package im.zhaojun.zfile.core.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标记登录入口方法，由登录日志拦截器记录登录日志与审计。
 *
 * @author zhaojun
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface LoginLogging {

    /**
     * 登录方式，写入登录日志与审计明细（如 PASSWORD、LDAP）。
     *
     * @return  登录方式标识
     */
    String method();

}