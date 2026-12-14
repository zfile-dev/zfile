package im.zhaojun.zfile.core.util;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.util.UrlPathHelper;

import java.io.IOException;

/**
 * @author zhaojun
 */
public class SpringMvcUtils {

    // 直接写 Location，避免容器将相对路径补成来自请求 Host 的绝对地址。
    public static void redirectToErrorPage(HttpServletResponse response, String location) throws IOException {
        response.resetBuffer();
        response.setStatus(HttpServletResponse.SC_FOUND);
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        response.setHeader(HttpHeaders.LOCATION, location);
        response.flushBuffer();
    }

    /**
     * 获取请求路径中与当前映射通配部分匹配的内容，返回已解码一次的路径。
     *
     * <p>命中映射使用 AntPathMatcher 时，Spring 通过 UrlPathHelper 得到已解码的查找路径并缓存在
     * {@link UrlPathHelper#PATH_ATTRIBUTE}；使用 PathPattern 时会移除该属性，查找路径保持编码。
     * 只在后一种情况解码，否则文件名中的 {@code %25} 等字面量会被再次解码。
     */
    public static String getExtractPathWithinPattern() {
        HttpServletRequest httpServletRequest = RequestHolder.getRequest();
        String path = (String) httpServletRequest.getAttribute(HandlerMapping.PATH_WITHIN_HANDLER_MAPPING_ATTRIBUTE);
        String bestMatchPattern = (String) httpServletRequest.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        AntPathMatcher apm = new AntPathMatcher();
        String extractedPath = apm.extractPathWithinPattern(bestMatchPattern, path);
        boolean lookupPathDecoded = httpServletRequest.getAttribute(UrlPathHelper.PATH_ATTRIBUTE) != null;
        return lookupPathDecoded ? extractedPath : StringUtils.decode(extractedPath);
    }

}