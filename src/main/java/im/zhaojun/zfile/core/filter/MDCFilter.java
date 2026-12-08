package im.zhaojun.zfile.core.filter;

import cn.hutool.core.util.IdUtil;
import cn.hutool.extra.spring.SpringUtil;
import im.zhaojun.zfile.core.constant.MdcConstant;
import im.zhaojun.zfile.core.util.ClientIpUtils;
import jakarta.servlet.*;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;

import java.io.IOException;

/**
 * MDC 过滤器, 用于写入 TraceId, 请求 IP, 用户名等信息到日志中.
 *
 * @author zhaojun
 */
@WebFilter(urlPatterns = "/*", asyncSupported = true)
public class MDCFilter implements Filter {

    private volatile CurrentUserIdProvider currentUserIdProvider;

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain filterChain) throws IOException, ServletException {
        HttpServletRequest httpServletRequest = (HttpServletRequest) request;
        HttpServletResponse httpServletResponse = (HttpServletResponse) response;

        MDC.put(MdcConstant.TRACE_ID, IdUtil.fastUUID());
        MDC.put(MdcConstant.IP, ClientIpUtils.getClientIp(httpServletRequest));
        MDC.put(MdcConstant.USER, getCurrentUserIdText());

        try {
            filterChain.doFilter(httpServletRequest, httpServletResponse);
        } finally {
            MDC.clear();
        }
    }

    /**
     * 获取当前请求用户 ID 文本. 过滤器由 Servlet 容器注册, 可能早于 Spring 上下文可用,
     * 因此对 {@link CurrentUserIdProvider} 采用懒查找, 取不到实现或无用户 ID 时回退空串.
     *
     * @return  当前用户 ID 文本, 无法解析时为空串
     */
    private String getCurrentUserIdText() {
        CurrentUserIdProvider provider = currentUserIdProvider;
        if (provider == null) {
            try {
                provider = SpringUtil.getBean(CurrentUserIdProvider.class);
            } catch (Exception e) {
                return "";
            }
            currentUserIdProvider = provider;
        }
        Integer userId = provider.getCurrentUserId();
        return userId == null ? "" : userId.toString();
    }

}