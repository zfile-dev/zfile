package im.zhaojun.zfile.core.util;

import java.net.URI;
import java.net.URISyntaxException;

/**
 * url 相关工具类
 *
 * @author zhaojun
 */
public class UrlUtils {

    /**
     * 判断 URL 是否以 http:// 或 https:// 开头，协议名不区分大小写
     *
     * @param   url
     *          URL 地址，不能为 null
     *
     * @return  是否包含协议部分
     */
    public static boolean hasScheme(String url) {
        return url.regionMatches(true, 0, "http://", 0, 7) || url.regionMatches(true, 0, "https://", 0, 8);
    }

    /**
     * 解析 http/https 绝对地址，协议名不区分大小写，不去除首尾空白
     *
     * @param   url
     *          URL 地址，可为 null
     *
     * @return  解析后的 URI；url 为 null、格式无效、协议不是 http/https 或缺少主机名时返回 null
     */
    public static URI parseHttpUri(String url) {
        if (url == null) {
            return null;
        }
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException e) {
            return null;
        }
        String scheme = uri.getScheme();
        boolean httpScheme = "http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme);
        return httpScheme && uri.getHost() != null ? uri : null;
    }

    /**
     * 提取 URL 的主机名，供日志和诊断输出时避免暴露完整地址
     *
     * @param   url
     *          URL 地址，可为 null
     *
     * @param   fallback
     *          url 为 null、格式无效或没有主机名时的返回值
     *
     * @return  主机名或 fallback
     */
    public static String safeHost(String url, String fallback) {
        if (url == null) {
            return fallback;
        }
        try {
            String host = new URI(url).getHost();
            return host == null ? fallback : host;
        } catch (URISyntaxException e) {
            return fallback;
        }
    }

    /**
     * 获取 URL 中的协议部分
     *
     * @param   url
     *          URL 地址
     *
     * @return  协议部分
     */
    public static String getSchema(String url) {
        if (StringUtils.startWithIgnoreCase(url, "http://")) {
            return "http";
        } else if (StringUtils.startWithIgnoreCase(url, "https://")) {
            return "https";
        } else {
            return "http";
        }
    }

    /**
     * 移除 URL 中的协议部分
     *
     * @param   url
     *          URL 地址
     *
     * @return  移除协议部分后的 URL
     */
    public static String removeScheme(String url) {
        if (StringUtils.startWithIgnoreCase(url, "http://")) {
            url = url.substring(7);
        } else if (StringUtils.startWithIgnoreCase(url, "https://")) {
            url = url.substring(8);
        }

        return url;
    }

    /**
     * 获取 URL 中的域名部分
     *
     * @param   url
     *          URL 地址
     *
     * @return  域名部分
     */
    public static String getDomain(String url) {
        if (!StringUtils.isEmpty(url)) {
            String newStr = url.replace("http://", "");
            newStr = newStr.replace("https://", "");

            int index = newStr.indexOf('/');
            if (index > 0) {
                newStr = newStr.substring(0, index);
            }

            String[] split = newStr.split(":");
            if (split.length > 1) {
                return split[0];
            } else {
                return newStr;
            }
        } else {
            return null;
        }
    }

}