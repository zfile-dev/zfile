package im.zhaojun.zfile.core.filter;

import im.zhaojun.zfile.core.constant.RuleTypeConstant;
import im.zhaojun.zfile.core.util.ClientIpUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.matcher.IRuleMatcher;
import im.zhaojun.zfile.core.util.matcher.RuleMatcherFactory;
import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;

/**
 * 检测访问的 IP 和 UA 是否符合系统安全设置中的规则
 *
 * @author zhaojun
 */
@Order(Integer.MIN_VALUE + 1)
@Component
public class SecurityFilter implements Filter {

    private volatile List<String> cachedIpBlocklist = Collections.emptyList();

    private volatile List<String> cachedUaBlocklist = Collections.emptyList();

    /**
     * 更新 IP 与 UA 黑名单缓存, 由配置模块在应用就绪及配置变更时推送.
     *
     * @param   ipBlocklist
     *          IP 黑名单规则列表, null 视为空列表
     * @param   uaBlocklist
     *          UA 黑名单规则列表, null 视为空列表
     */
    public void updateBlocklists(List<String> ipBlocklist, List<String> uaBlocklist) {
        cachedIpBlocklist = ipBlocklist == null ? Collections.emptyList() : List.copyOf(ipBlocklist);
        cachedUaBlocklist = uaBlocklist == null ? Collections.emptyList() : List.copyOf(uaBlocklist);
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain filterChain) throws IOException, ServletException {
        HttpServletRequest httpServletRequest = (HttpServletRequest) request;
        HttpServletResponse httpServletResponse = (HttpServletResponse) response;

        String currentAccessIp = ClientIpUtils.getRequiredClientIp(httpServletRequest);
        if (isBlocked(RuleTypeConstant.IP, cachedIpBlocklist, currentAccessIp)) {
            sendForbiddenResponse(httpServletResponse);
            return;
        }

        String userAgent = httpServletRequest.getHeader(HttpHeaders.USER_AGENT);
        if (isBlocked(RuleTypeConstant.SPRING_SIMPLE, cachedUaBlocklist, userAgent)) {
            sendForbiddenResponse(httpServletResponse);
            return;
        }

        filterChain.doFilter(httpServletRequest, httpServletResponse);
    }

    private boolean isBlocked(String ruleType, List<String> blocklist, String value) {
        if (blocklist.isEmpty() || StringUtils.isBlank(value)) {
            return false;
        }
        IRuleMatcher matcher = RuleMatcherFactory.getRuleMatcher(ruleType);
        return matcher != null && matcher.matchAny(blocklist, value);
    }

    private void sendForbiddenResponse(HttpServletResponse response) throws IOException {
        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setContentType(MediaType.TEXT_PLAIN_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("Access Denied");
    }

}