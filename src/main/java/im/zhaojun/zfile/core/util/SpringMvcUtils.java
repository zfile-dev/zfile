package im.zhaojun.zfile.core.util;

import org.springframework.util.AntPathMatcher;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.util.UrlPathHelper;

import jakarta.servlet.http.HttpServletRequest;

/**
 * @author zhaojun
 */
public class SpringMvcUtils {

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