package im.zhaojun.zfile.module.storage.support;

import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.SystemException;
import im.zhaojun.zfile.core.exception.status.NotFoundAccessException;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupport;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

public class Open115ApiClient {

    public static final String PATH_INFO_URL = "https://proapi.115.com/open/folder/get_info";

    private final Supplier<RestClient> client;

    private final Supplier<String> accessToken;

    private final UnaryOperator<String> renewRejectedToken;

    public Open115ApiClient(Supplier<RestClient> client, Supplier<String> accessToken, UnaryOperator<String> renewRejectedToken) {
        this.client = client;
        this.accessToken = accessToken;
        this.renewRejectedToken = renewRejectedToken;
    }

    public String currentAccessToken() {
        return accessToken.get();
    }

    public ObjectNode request(String url, HttpMethod method, Map<String, Object> form, Map<String, List<String>> headers) {
        String token = currentAccessToken();
        try {
            return send(url, method, form, headers, token);
        } catch (ApiFailure failure) {
            if (!failure.accessRejected()) {
                throw failure;
            }
            return send(url, method, form, headers, renewRejectedToken.apply(token));
        }
    }

    public ObjectNode refresh(String url, String refreshToken) {
        return send(url, HttpMethod.POST, Map.of("refresh_token", refreshToken), Map.of(), null);
    }

    private ObjectNode send(String url, HttpMethod method, Map<String, Object> form, Map<String, List<String>> headers, String token) {
        boolean query = method == HttpMethod.GET;
        RestClient.RequestBodySpec request = client.get().method(method)
                .uri(query ? RestClientSupport.toUri(url, form) : RestClientSupport.toUri(url));
        request.headers(h -> {
            if (headers != null) {
                headers.forEach(h::addAll);
            }
            if (token != null) {
                h.setBearerAuth(token);
            }
        });
        if (!query) {
            MediaType type = PATH_INFO_URL.equals(url) || url.endsWith("/upload/init")
                    ? MediaType.MULTIPART_FORM_DATA : MediaType.APPLICATION_FORM_URLENCODED;
            request.contentType(type).body(RestClientSupport.toFormData(form));
        }

        String body;
        try {
            body = request.retrieve().body(String.class);
        } catch (RestClientResponseException e) {
            if (PATH_INFO_URL.equals(url) && e.getStatusCode().value() == 404) {
                throw new NotFoundAccessException(ErrorCode.BIZ_FILE_NOT_EXIST);
            }
            ObjectNode error = null;
            try {
                error = JsonUtil.parseObjectNode(e.getResponseBodyAsString());
            } catch (RuntimeException ignored) {
                // 网关错误页也保留 HTTP 状态与响应摘要。
            }
            if (error != null && error.hasNonNull("code") && e.getStatusCode().is4xxClientError()) {
                throw failure(url, error, e);
            }
            throw new SystemException("statusCode: " + e.getStatusCode().value() + ", responseBody: "
                    + LogSanitizer.summarize(e.getResponseBodyAsString()), e);
        } catch (RestClientException e) {
            throw new SystemException("请求失败: " + e.getMessage(), e);
        }
        ObjectNode result;
        try {
            result = JsonUtil.parseObjectNode(body);
        } catch (RuntimeException e) {
            throw new SystemException("请求失败, 响应体解析失败: " + LogSanitizer.summarize(body), e);
        }
        if (result == null) {
            throw new SystemException("请求失败, 响应体解析失败: " + LogSanitizer.summarize(body));
        }
        if (!result.path("state").asBoolean()) {
            throw failure(url, result, null);
        }
        return result;
    }

    private static RuntimeException failure(String url, ObjectNode response, Throwable cause) {
        String message = response.path("message").asText(null);
        if (PATH_INFO_URL.equals(url) && ("文件不存在".equals(message) || "目录不存在".equals(message)
                || "文件或目录不存在".equals(message) || "路径不存在".equals(message))) {
            return new NotFoundAccessException(ErrorCode.BIZ_FILE_NOT_EXIST);
        }
        return new ApiFailure(response.path("code").asText(null), message, cause);
    }

    public static class ApiFailure extends SystemException {

        private final String remoteCode;

        private ApiFailure(String code, String message, Throwable cause) {
            super("请求失败, 响应消息: " + message + ", 响应码: " + code, cause);
            this.remoteCode = code;
        }

        boolean accessRejected() {
            return "40140125".equals(remoteCode) || "40140126".equals(remoteCode);
        }

        public boolean requiresAuthorization() {
            return switch (remoteCode == null ? "" : remoteCode) {
                case "40140116", "40140119", "40140120", "40140137" -> true;
                default -> false;
            };
        }

    }

}