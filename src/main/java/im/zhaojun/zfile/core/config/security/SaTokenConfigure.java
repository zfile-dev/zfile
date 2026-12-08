package im.zhaojun.zfile.core.config.security;

import cn.dev33.satoken.stp.StpUtil;
import cn.dev33.satoken.strategy.SaFirewallStrategy;
import cn.dev33.satoken.strategy.hooks.SaFirewallCheckHookForPathDangerCharacter;
import jakarta.annotation.PostConstruct;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * SaToken 权限配置, 配置管理员才能访问管理员功能.
 *
 * @author zhaojun
 */
@Configuration
public class SaTokenConfigure implements WebMvcConfigurer {

    /**
     * 注册权限校验拦截器。
     *
     * <p>路径判定交给 Spring 拦截器注册器的 include/exclude 模式：其匹配的是路由解析时缓存的规范化
     * lookupPath（已去除分号矩阵参数、URL 解码、合并连续斜杠），匹配引擎也与路由一致。不能用
     * sa-token 的 SaRouter 按原始 requestURI 判定，否则 /;/api/admin/** 这类等价路径会跳过鉴权但仍被路由。</p>
     *
     * @param   registry
     *          拦截器注册器
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // 注解鉴权拦截器：使 @SaCheckLogin/@SaCheckRole 等注解对所有控制器生效。
        registry.addInterceptor(new RequestDispatchSaInterceptor())
                .addPathPatterns("/**")
                .excludePathPatterns("/error", "/error/**");

        // 管理接口拦截器：注解鉴权已由上面的拦截器执行，这里关闭避免重复校验。
        registry.addInterceptor(new RequestDispatchSaInterceptor(handle -> {
            StpUtil.checkLogin();
            StpUtil.checkRole("admin");
        }).isAnnotation(false))
                .addPathPatterns("/api/admin/**")
                .excludePathPatterns("/error", "/error/**");
    }

    /**
     * 关闭危险字符检查，允许文件名包含分号等合法特殊字符；路径安全由 FileUtils.checkPathSecurity 校验，其他防火墙检查保留。
     */
    @PostConstruct
    public void disableSaTokenPathDangerCharacterHook() {
        SaFirewallStrategy.instance.removeHook(SaFirewallCheckHookForPathDangerCharacter.class);
    }

}