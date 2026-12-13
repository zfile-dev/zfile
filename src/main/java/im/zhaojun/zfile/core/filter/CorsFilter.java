package im.zhaojun.zfile.core.filter;

import cn.hutool.core.util.ObjectUtil;
import im.zhaojun.zfile.core.constant.ZFileHttpHeaderConstant;
import im.zhaojun.zfile.core.util.StringUtils;
import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.cors.CorsUtils;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/**
 * 跨域支持, 对所有请求始终生效, 没有开关. 允许的来源回显请求的 Origin (无 Origin 时为 *), 不允许携带 Cookie 等凭据;
 * 预检请求在此直接返回, 不进入后续过滤器.
 *
 * @author zhaojun
 */
@Order(Integer.MIN_VALUE)
@Component
public class CorsFilter implements Filter {

    public static final String MCP_ENDPOINT_PATH = "/api/mcp";

    public static boolean isMcpEndpointRequest(HttpServletRequest request) {
        return request.getRequestURI().equals(request.getContextPath() + MCP_ENDPOINT_PATH);
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain) throws IOException, ServletException {
        HttpServletRequest httpServletRequest = (HttpServletRequest) request;
        HttpServletResponse httpServletResponse = (HttpServletResponse) response;

        if (httpServletRequest.getRequestURI().equals("/favicon.ico")) {
            return;
        }

        if (isMcpEndpointRequest(httpServletRequest)) {
            chain.doFilter(request, response);
            return;
        }

        String header = httpServletRequest.getHeader(HttpHeaders.ORIGIN);

        List<String> allowHeaders = Arrays.asList(
                "Origin", "X-Requested-With", "Content-Type", "Accept",
                ZFileHttpHeaderConstant.ZFILE_TOKEN, ZFileHttpHeaderConstant.AXIOS_REQUEST, ZFileHttpHeaderConstant.AXIOS_FROM,
                "Tus-Resumable", "Upload-Metadata", "Upload-Length", "Upload-Offset", "Upload-Checksum", "Upload-Secret",
                "Upload-Defer-Length", "Upload-Concat");
        httpServletResponse.setHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, ObjectUtil.defaultIfNull(header, "*"));
        httpServletResponse.setHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS, StringUtils.join(",", allowHeaders));
        httpServletResponse.setHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS, "GET, POST, PUT, DELETE, OPTIONS, PATCH, HEAD");
        httpServletResponse.setHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "false");
        httpServletResponse.setHeader(HttpHeaders.ACCESS_CONTROL_MAX_AGE, "600");
        httpServletResponse.setHeader(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, "Tus-Resumable,Upload-Offset,Upload-Length,Upload-Expires,Location");

        if (!CorsUtils.isPreFlightRequest(httpServletRequest)) {
            chain.doFilter(httpServletRequest, httpServletResponse);
        }
    }

}