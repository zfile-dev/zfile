package im.zhaojun.zfile.core.filter;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;

import java.io.IOException;

/**
 * 为 PWA 入口文件和 Vite 哈希产物设置 HTTP 缓存策略.
 *
 * @author zhaojun
 */
@WebFilter(urlPatterns = {"/index.html", "/zfile.config.json", "/sw.js", "/manifest.webmanifest", "/assets/*"})
public class StaticResourceCacheControlFilter implements Filter {

    private static final String NO_CACHE = "no-cache";

    private static final String IMMUTABLE = "max-age=31536000, immutable";

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;

        String uri = httpRequest.getRequestURI();
        if (uri.endsWith("/index.html") || uri.endsWith("/zfile.config.json")
                || uri.endsWith("/sw.js") || uri.endsWith("/manifest.webmanifest")) {
            httpResponse.setHeader(HttpHeaders.CACHE_CONTROL, NO_CACHE);
        } else {
            httpResponse.setHeader(HttpHeaders.CACHE_CONTROL, IMMUTABLE);
        }

        chain.doFilter(request, response);
    }

}