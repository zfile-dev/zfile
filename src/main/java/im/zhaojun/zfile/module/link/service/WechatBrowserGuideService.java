package im.zhaojun.zfile.module.link.service;

import im.zhaojun.zfile.core.util.HtmlTemplateUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

/**
 * 识别微信内置浏览器的下载请求，返回外部浏览器打开引导页。
 *
 * @author zhaojun
 */
@Slf4j
@Service
public class WechatBrowserGuideService {

    /**
     * 微信内置浏览器 UA 特征标识.
     */
    private static final String WECHAT_UA_FLAG = "MicroMessenger";

    /**
     * 引导页跳回原链接时附加的参数, 用于跳过二次拦截(回环保护).
     */
    public static final String GUIDE_BYPASS_PARAM = "wxguide";

    /**
     * 引导页 HTML 模板路径.
     */
    private static final String GUIDE_TEMPLATE_PATH = "templates/wechat-download-guide.html";

    /**
     * 缓存的引导页模板内容, 类初始化时加载一次.
     */
    private static final String GUIDE_TEMPLATE = HtmlTemplateUtils.loadTemplate(GUIDE_TEMPLATE_PATH);

    /**
     * 判断是否需要微信下载引导；wxguide 参数用于避免重复跳转。
     *
     * @param   request
     *          当前 HTTP 请求
     * @return  需要返回引导页返回 true, 否则 false
     */
    public boolean shouldInterceptForWechat(HttpServletRequest request) {
        if (request == null) {
            return false;
        }

        // 回环保护: 引导页已带 wxguide 跳回, 不再拦截
        if (request.getParameter(GUIDE_BYPASS_PARAM) != null) {
            return false;
        }

        String userAgent = request.getHeader(HttpHeaders.USER_AGENT);
        if (!StringUtils.containsIgnoreCase(userAgent, WECHAT_UA_FLAG)) {
            return false;
        }

        // 仅拦顶层页面导航; 内嵌 <img>/<video> 等资源请求的 Accept 不含 text/html, 避免误伤
        String accept = request.getHeader(HttpHeaders.ACCEPT);
        return StringUtils.containsIgnoreCase(accept, MediaType.TEXT_HTML_VALUE);
    }

    /**
     * 返回携带当前下载地址的微信引导页。
     *
     * @param   request
     *          当前 HTTP 请求
     * @param   showFileName
     *          末段是否为真文件名(直链 true 展示文件框, 短链 false 隐藏)
     * @return  text/html 引导页响应
     */
    public ResponseEntity<String> buildGuideResponse(HttpServletRequest request, boolean showFileName) {
        // 使用相对地址, 规避反向代理导致的 getRequestURL host 错误; 复制链接由前端 location.origin 拼接
        String relativeUrl = request.getRequestURI();
        String queryString = request.getQueryString();
        if (StringUtils.isNotEmpty(queryString)) {
            relativeUrl = relativeUrl + "?" + queryString;
        }

        // 反射进 HTML 前转义(putEscaped 内部使用 HtmlUtils.htmlEscape), 防反射型 XSS
        String html = HtmlTemplateUtils.render(GUIDE_TEMPLATE, HtmlTemplateUtils.variables()
                .putEscaped("targetUrl", relativeUrl)
                .putRaw("showName", showFileName ? "1" : "")
                .build());

        return ResponseEntity.ok()
                .contentType(new MediaType(MediaType.TEXT_HTML, java.nio.charset.StandardCharsets.UTF_8))
                .header(HttpHeaders.CACHE_CONTROL, "no-cache, no-store, must-revalidate, private")
                .header(HttpHeaders.PRAGMA, "no-cache")
                .header(HttpHeaders.EXPIRES, "0")
                .body(html);
    }

}