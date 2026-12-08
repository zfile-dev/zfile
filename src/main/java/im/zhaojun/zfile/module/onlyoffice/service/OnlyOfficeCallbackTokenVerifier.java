package im.zhaojun.zfile.module.onlyoffice.service;

import cn.hutool.core.util.StrUtil;
import tools.jackson.databind.JsonNode;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.onlyoffice.model.OnlyOfficeCallback;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * 解析 OnlyOffice 回调令牌并读取其中已签名的回调数据。
 *
 * @author zhaojun
 */
@Slf4j
@Component
public class OnlyOfficeCallbackTokenVerifier {

    /** OnlyOffice token-in-header 模式下 Authorization 头的 token 前缀（大小写不敏感匹配）。 */
    private static final String BEARER_PREFIX = "Bearer ";

    /**
     * 解析 OnlyOffice 回调 JWT，优先读取 Authorization 头，无有效值时读取请求体 token。
     * 兼容默认的请求头投递与 token.outbox.inBody=true 的请求体投递。
     *
     * @param   authorization
     *          Authorization 请求头原始值，可能为 null
     *
     * @param   bodyToken
     *          请求体 token 字段值，可能为 null
     *
     * @return  解析出的 JWT token；header 与 body 均无有效值时返回 null
     */
    public String resolveToken(String authorization, String bodyToken) {
        if (StrUtil.isNotBlank(authorization)) {
            String headerValue = authorization.trim();
            // 去除大小写不敏感的 "Bearer " 前缀；无前缀时按整体即为 token 处理
            if (headerValue.length() >= BEARER_PREFIX.length()
                    && headerValue.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
                headerValue = headerValue.substring(BEARER_PREFIX.length()).trim();
            }
            if (StrUtil.isNotBlank(headerValue)) {
                return headerValue;
            }
        }
        return StrUtil.isNotBlank(bodyToken) ? bodyToken.trim() : null;
    }

    /**
     * 从已验签的回调 JWT 读取回调数据。请求体中的同名字段没有签名，保存和失败记录只能依据 token 内的数据；
     * token-in-header 模式的回调字段包裹在 payload claim 下，token-in-body 模式直接位于顶层。
     *
     * @param   token
     *          已验签的 JWT token
     *
     * @return  token 内的回调数据；没有回调 key 时（例如编辑器配置 token）或载荷无法解析时返回 null
     */
    public OnlyOfficeCallback parseVerifiedCallback(String token) {
        try {
            String claimsJson = new String(Base64.getUrlDecoder().decode(token.split("\\.")[1]), StandardCharsets.UTF_8);
            JsonNode claims = JsonUtil.parseNode(claimsJson);
            JsonNode wrapped = claims.get("payload");
            OnlyOfficeCallback callback = JsonUtil.treeToValue(
                    wrapped != null && wrapped.isObject() ? wrapped : claims, OnlyOfficeCallback.class);
            return StrUtil.isBlank(callback.getKey()) ? null : callback;
        } catch (RuntimeException e) {
            log.warn("OnlyOffice 回调 Token 载荷解析失败", e);
            return null;
        }
    }

}