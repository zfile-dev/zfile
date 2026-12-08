package im.zhaojun.zfile.module.storage.service.base;

import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.net.rest.config.RestClientProfile;
import im.zhaojun.zfile.core.net.rest.manager.RestClientHandle;
import im.zhaojun.zfile.core.net.rest.manager.RestClientManager;
import im.zhaojun.zfile.core.util.Lazy;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.storage.model.param.RestClientParam;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.function.Supplier;

/**
 * 以 OAuth 访问令牌调用服务商 HTTP 接口的存储源：按存储源参数构建 RestClient，统一令牌续期取值与请求异常翻译。
 *
 * @author zhaojun
 */
public abstract class AbstractOAuthRestClientService<P extends RestClientParam> extends AbstractProxyTransferService<P>
        implements RefreshTokenService {

    /**
     * RestClient 管理器，用于复用连接池与日志配置。
     */
    private final RestClientManager restClientManager = new RestClientManager();

    /**
     * 附带 {@link #authInterceptor()} 的 RestClient 句柄。
     */
    private final Lazy<RestClientHandle> restClientHandle = new Lazy<>(() ->
        restClientManager.create(this::configureRestClient, authInterceptor())
    );

    /**
     * 不附带鉴权拦截器的 RestClient 句柄，供换取令牌等不能携带访问令牌的请求使用。
     */
    private final Lazy<RestClientHandle> plainRestClientHandle = new Lazy<>(() ->
        restClientManager.create(this::configureRestClient)
    );

    /**
     * 为服务商请求附加访问令牌的拦截器；返回 null 时 {@link #restClient()} 不附加令牌，由调用方自行设置鉴权头。
     *
     * @return  鉴权拦截器，可为 null
     */
    protected ClientHttpRequestInterceptor authInterceptor() {
        return null;
    }

    /**
     * 服务商接口的请求限速 QPS；返回 null 或不大于 0 时不限速。
     *
     * @return  限速 QPS
     */
    protected Double rateLimitQps() {
        return null;
    }

    /**
     * 获取 RestClient 句柄，支持普通请求和流式下载两种模式。
     *
     * @return  RestClient 句柄
     */
    protected RestClientHandle restClientHandle() {
        return restClientHandle.get();
    }

    /**
     * 获取附带鉴权拦截器的 RestClient，带有基础超时与日志配置。
     *
     * @return  用于调用服务商接口的 RestClient
     */
    protected RestClient restClient() {
        return restClientHandle().getRestClient();
    }

    /**
     * 获取关闭响应缓存和 HTTP 日志的流式 RestClient，避免大文件响应被完整读入内存。
     *
     * @return  用于流式传输的 RestClient
     */
    protected RestClient streamingRestClient() {
        return restClientHandle().getStreamingRestClient();
    }

    /**
     * 获取不附带鉴权拦截器的 RestClient。
     *
     * @return  不附带访问令牌的 RestClient
     */
    protected RestClient plainRestClient() {
        return plainRestClientHandle.get().getRestClient();
    }

    /**
     * 执行服务商请求，把 RestClient 异常翻译为携带 {@link ErrorCode#SYSTEM_ERROR} 的 SystemException：
     * 服务商返回错误状态码时信息含状态码与响应摘要（响应体经 {@link LogSanitizer#summarize} 脱敏，不原样拼入），
     * 传输失败时信息含原始原因；原异常保留为 cause。
     *
     * @param   action
     *          发起请求并返回结果的操作
     *
     * @return  请求结果
     */
    protected <T> T executeWithTranslate(Supplier<T> action) {
        try {
            return action.get();
        } catch (RestClientResponseException e) {
            String msg = String.format("statusCode: %s, responseBody: %s", e.getStatusCode().value(),
                    LogSanitizer.summarize(e.getResponseBodyAsString()));
            throw new SystemException(ErrorCode.SYSTEM_ERROR.getCode(), msg, e);
        } catch (RestClientException e) {
            throw new SystemException(ErrorCode.SYSTEM_ERROR.getCode(), "请求失败: " + e.getMessage(), e);
        }
    }

    /**
     * 执行令牌端点请求。端点以错误状态码返回 OAuth 2.0 错误响应（RFC 6749 5.2 节，含 {@code error} 字段）时，
     * 异常信息为 "{failurePrefix}: error (error_description)"，保留 invalid_grant、unauthorized_client 等原因；
     * 响应体不含 {@code error} 字段时按 {@link #executeWithTranslate} 翻译。
     *
     * @param   failurePrefix
     *          令牌端点拒绝时的异常信息前缀
     *
     * @param   action
     *          发起令牌请求并返回结果的操作
     *
     * @return  请求结果
     */
    protected <T> T executeTokenRequest(String failurePrefix, Supplier<T> action) {
        return executeWithTranslate(() -> {
            try {
                return action.get();
            } catch (RestClientResponseException e) {
                String oauthError = oauthTokenError(e.getResponseBodyAsString());
                if (oauthError == null) {
                    throw e;
                }
                throw new SystemException(ErrorCode.SYSTEM_ERROR.getCode(), failurePrefix + ": " + oauthError, e);
            }
        });
    }

    /**
     * 描述令牌端点的错误响应体：含 OAuth 2.0 {@code error} 字段时返回 "error (error_description)"，
     * 否则返回 {@link LogSanitizer#summarize} 的摘要。{@code error_description} 是服务商给出的说明文本，不含凭据，原样保留。
     *
     * @param   responseBody
     *          令牌端点响应体
     *
     * @return  错误描述
     */
    protected static String describeTokenErrorBody(String responseBody) {
        String oauthError = oauthTokenError(responseBody);
        return oauthError != null ? oauthError : LogSanitizer.summarize(responseBody);
    }

    private static String oauthTokenError(String responseBody) {
        ObjectNode body;
        try {
            body = JsonUtil.parseObjectNode(responseBody);
        } catch (RuntimeException e) {
            return null;
        }
        if (body == null) {
            return null;
        }
        String error = body.path("error").asText(null);
        if (StringUtils.isBlank(error)) {
            return null;
        }
        String description = body.path("error_description").asText(null);
        return StringUtils.isBlank(description) ? error : error + " (" + description + ")";
    }

    /**
     * 获取当前有效的 AccessToken，缓存缺失或过期时先刷新。
     *
     * @return  未过期的 AccessToken
     */
    protected String checkExpiredAndGetAccessToken() {
        return ensureFreshTokenInfo(storageId, getStorageSimpleInfo()).getData().getAccessToken();
    }

    private void configureRestClient(RestClientProfile.RestClientProfileBuilder builder) {
        applyStorageRestClientDefaults(builder);
        Double qps = rateLimitQps();
        if (qps != null && qps > 0) {
            builder.rateLimitQps(qps);
        }
    }

}