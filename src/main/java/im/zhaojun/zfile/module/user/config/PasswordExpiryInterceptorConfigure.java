package im.zhaojun.zfile.module.user.config;

import cn.dev33.satoken.stp.StpUtil;
import im.zhaojun.zfile.core.config.security.RequestDispatchSaInterceptor;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.user.service.PasswordPolicyService;
import im.zhaojun.zfile.module.user.util.ZFileAuthUtil;
import jakarta.annotation.Resource;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 密码过期强制改密拦截配置, 对密码已过期的登录用户拦截其凭会话身份访问的受保护接口.
 *
 * @author zhaojun
 */
@Configuration
public class PasswordExpiryInterceptorConfigure implements WebMvcConfigurer {

    @Resource
    private PasswordPolicyService passwordPolicyService;

    /**
     * 注册密码过期校验拦截器。
     *
     * <p>匹配路径与 Spring 路由使用同一规范化 lookupPath，因此无法用变形路径绕过校验；
     * 注解鉴权已由全局拦截器执行，此处不再重复（isAnnotation(false)）。</p>
     *
     * <p>放行路径均不依赖会话身份：</p>
     * <ul>
     *   <li>/api/site/**：站点公共配置，前端渲染登录页和改密页时使用；</li>
     *   <li>/onlyOffice/callback：文档服务器 JWT 回调；</li>
     *   <li>/onlyOffice/history/blob：由 token 鉴权；</li>
     *   <li>/api/file/thumbnail/**、/api/share/thumbnail/**：由地址签名鉴权。</li>
     *   <li>/api/thumbnail/cache/**：缩略图管理页的图片地址，由有时效的地址签名鉴权。</li>
     * </ul>
     *
     * @param   registry
     *          拦截器注册器
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new RequestDispatchSaInterceptor(handle -> {
            if (StpUtil.isLogin() && passwordPolicyService.isPasswordExpired(ZFileAuthUtil.getCurrentUser())) {
                // 已登录用户密码过期时返回 43020，由前端跳转到改密页。
                throw new BizException(ErrorCode.BIZ_PASSWORD_EXPIRED);
            }
        }).isAnnotation(false))
                .addPathPatterns("/api/**", "/onlyOffice/**", "/user/preference/**", "/user/passkey/**",
                        "/user/2fa/**")
                .excludePathPatterns("/api/site/**", "/onlyOffice/callback", "/onlyOffice/history/blob",
                        "/api/file/thumbnail/**", "/api/share/thumbnail/**", "/api/thumbnail/cache/**", "/error",
                        "/error/**");
    }

}