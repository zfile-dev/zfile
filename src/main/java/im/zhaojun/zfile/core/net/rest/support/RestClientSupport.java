package im.zhaojun.zfile.core.net.rest.support;

import im.zhaojun.zfile.core.net.rest.config.RestClientProfile;
import im.zhaojun.zfile.core.net.rest.enums.HttpLogLevel;
import im.zhaojun.zfile.core.net.rest.manager.RestClientHandle;
import im.zhaojun.zfile.core.net.rest.manager.RestClientManager;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * RestClient 通用封装，供非存储场景复用。
 *
 * <p>默认日志级别为 NONE，避免低频调用日志污染。</p>
 */
public final class RestClientSupport {

    private static volatile RestClientManager restClientManager = new RestClientManager();

    private RestClientSupport() {
    }

    /**
     * 替换创建句柄所用的管理器并返回替换前的管理器。
     *
     * <p>仅供同包的测试支持类调用，使硬编码目标地址的静态调用点可指向假后端。</p>
     *
     * @param   manager
     *          替换后的管理器
     *
     * @return  替换前的管理器
     */
    static RestClientManager swapManager(RestClientManager manager) {
        RestClientManager previous = restClientManager;
        restClientManager = manager;
        return previous;
    }

    /**
     * 使用默认配置创建 RestClient 句柄。
     *
     * @return  RestClient 句柄
     */
    public static RestClientHandle createHandle() {
        return createHandle((Consumer<RestClientProfile.RestClientProfileBuilder>) null);
    }

    /**
     * 使用自定义配置创建 RestClient 句柄。
     *
     * @param   customizer
     *          配置自定义器
     *
     * @return  RestClient 句柄
     */
    public static RestClientHandle createHandle(Consumer<RestClientProfile.RestClientProfileBuilder> customizer) {
        return restClientManager.create(builder -> {
            builder.logLevel(HttpLogLevel.NONE);
            if (customizer != null) {
                customizer.accept(builder);
            }
        });
    }

    /**
     * 使用指定配置创建 RestClient 句柄。
     *
     * @param   profile
     *          客户端配置
     *
     * @return  RestClient 句柄
     */
    public static RestClientHandle createHandle(RestClientProfile profile) {
        return restClientManager.create(profile);
    }

    /**
     * 将参数转换为 URL Query 字符串（不带 ?）。
     *
     * @param   params
     *          参数集合
     *
     * @return  Query 字符串
     */
    public static String toQueryParams(Map<String, ?> params) {
        UriComponentsBuilder builder = UriComponentsBuilder.newInstance();
        Map<String, Object> uriVariables = new LinkedHashMap<>();
        if (params != null) {
            params.forEach((key, value) -> {
                if (value != null) {
                    // 先将值作为 URI 变量再编码，确保 query 中的加号等保留字符按数据本身编码，
                    // 避免服务端按表单语义把字面量 "+" 解码为空格。
                    String variableName = "queryParam" + uriVariables.size();
                    builder.queryParam(key, "{" + variableName + "}");
                    uriVariables.put(variableName, value);
                }
            });
        }
        String query = builder.encode().buildAndExpand(uriVariables).getQuery();
        return query == null ? "" : query;
    }

    /**
     * 将参数严格编码后追加到 URL，保留原 URL 中已有的 Query 与 Fragment。
     *
     * @param   url
     *          原始 URL
     *
     * @param   params
     *          待追加参数
     *
     * @return  追加 Query 后的 URL
     */
    public static String appendQueryParams(String url, Map<String, ?> params) {
        String query = toQueryParams(params);
        if (query.isEmpty()) {
            return url;
        }

        int fragmentIndex = url.indexOf('#');
        String baseUrl = fragmentIndex < 0 ? url : url.substring(0, fragmentIndex);
        String fragment = fragmentIndex < 0 ? "" : url.substring(fragmentIndex);
        String separator;
        if (!baseUrl.contains("?")) {
            separator = "?";
        } else if (baseUrl.endsWith("?") || baseUrl.endsWith("&")) {
            separator = "";
        } else {
            separator = "&";
        }
        return baseUrl + separator + query + fragment;
    }

    /**
     * 将原始查询参数编码一次后构造为 URI。
     *
     * @param   url
     *          基础 URL，可包含已有 Query 或 Fragment
     * @param   params
     *          原始查询参数
     *
     * @return  可直接传给 RestClient 的 URI
     */
    public static URI toUri(String url, Map<String, ?> params) {
        return URI.create(appendQueryParams(url, params));
    }

    /**
     * 将已按 URI 规则编码的完整 URL 转为 URI。
     *
     * @param   encodedUrl
     *          已编码的完整 URL
     *
     * @return  可直接传给 RestClient 的 URI
     */
    public static URI toUri(String encodedUrl) {
        return URI.create(encodedUrl);
    }

    /**
     * 将参数转换为表单数据。
     *
     * @param   params
     *          参数集合
     *
     * @return  表单数据
     */
    public static MultiValueMap<String, String> toFormData(Map<String, ?> params) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        if (params != null) {
            params.forEach((key, value) -> {
                if (value != null) {
                    form.add(key, String.valueOf(value));
                }
            });
        }
        return form;
    }

}