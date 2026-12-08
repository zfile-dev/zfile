package im.zhaojun.zfile.core.util;

import java.net.URI;

/**
 * 本地代理下载地址工具类。
 *
 * @author zhaojun
 */
public final class LocalProxyDownloadUtils {

    private static final String PROXY_DOWNLOAD_PREFIX = "/pd/";

    private LocalProxyDownloadUtils() {
    }

    /**
     * 解析可本地转发的代理下载地址：已是相对代理路径（{@code /pd/} 前缀）时直接返回，
     * 否则按同源规则解析绝对地址。
     *
     * @param   downloadUrl
     *          下载地址（相对代理路径或绝对地址）
     * @param   backendUrl
     *          当前后端地址
     * @return  可用于 RequestDispatcher 的本地路径；非本地代理下载则返回 null
     */
    public static String resolveDispatchPath(String downloadUrl, String backendUrl) {
        if (StringUtils.startWith(downloadUrl, PROXY_DOWNLOAD_PREFIX)) {
            return downloadUrl;
        }
        return resolveSameOriginProxyDispatchPath(downloadUrl, backendUrl);
    }

    /**
     * 解析与当前后端同源的代理下载地址。
     *
     * @param   downloadUrl
     *          下载地址
     * @param   backendUrl
     *          当前后端地址
     * @return  可用于 RequestDispatcher 的本地路径；非同源代理下载则返回 null
     */
    public static String resolveSameOriginProxyDispatchPath(String downloadUrl, String backendUrl) {
        if (StringUtils.isBlank(downloadUrl) || StringUtils.isBlank(backendUrl)) {
            return null;
        }
        try {
            URI uri = URI.create(downloadUrl);
            String path = uri.getRawPath();
            if (path == null || !path.startsWith(PROXY_DOWNLOAD_PREFIX)) {
                return null;
            }
            URI backendUri = URI.create(backendUrl);
            if (!isSameOrigin(uri, backendUri)) {
                return null;
            }
            String query = uri.getRawQuery();
            return StringUtils.isBlank(query) ? path : path + "?" + query;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 当指定查询参数不存在时，向 URL 追加该参数。
     *
     * @param   url
     *          原始 URL
     * @param   name
     *          参数名
     * @param   value
     *          参数值
     * @return  追加后的 URL
     */
    public static String appendQueryParamIfAbsent(String url, String name, String value) {
        if (StringUtils.isBlank(url) || StringUtils.isBlank(name)) {
            return url;
        }
        try {
            URI uri = URI.create(url);
            String rawQuery = uri.getRawQuery();
            if (StringUtils.isNotBlank(rawQuery)) {
                String[] queryParts = rawQuery.split("&");
                for (String queryPart : queryParts) {
                    int equalIndex = queryPart.indexOf('=');
                    String queryName = equalIndex >= 0 ? queryPart.substring(0, equalIndex) : queryPart;
                    if (StringUtils.equals(queryName, name)) {
                        return url;
                    }
                }
            }
        } catch (Exception ignored) {
            // URL 解析失败时按字符串直接追加参数
        }
        return url + (url.contains("?") ? "&" : "?") + name + "=" + value;
    }

    public static String buildAttachmentUrl(String publicUrl, String sourceUrl, String backendUrl) {
        if (resolveDispatchPath(sourceUrl, backendUrl) == null) {
            return null;
        }
        return appendQueryParamIfAbsent(publicUrl, "download", "true");
    }

    private static boolean isSameOrigin(URI a, URI b) {
        return StringUtils.equalsIgnoreCase(a.getScheme(), b.getScheme())
                && StringUtils.equalsIgnoreCase(a.getHost(), b.getHost())
                && resolvePort(a) == resolvePort(b);
    }

    private static int resolvePort(URI uri) {
        if (uri.getPort() > -1) {
            return uri.getPort();
        }
        return "https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80;
    }

}