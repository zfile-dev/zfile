package im.zhaojun.zfile.module.storage.oauth2.service;

import cn.hutool.core.codec.Base64;
import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.module.storage.model.request.OAuth2AuthorizeRequest;
import im.zhaojun.zfile.module.storage.model.result.OAuth2AuthorizationResult;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 管理端授权会话只保存在当前进程，十分钟后或进程重启后失效；应用密钥不进入浏览器授权地址。
 */
@Service
@RequiredArgsConstructor
public class OAuth2AuthorizationSessionService {

    private static final String STATE_PREFIX = "zfile-paste.";

    private static final SecureRandom RANDOM = new SecureRandom();

    private final Clock clock;

    private final Map<String, Session> sessions = new ConcurrentHashMap<>();

    public OAuth2AuthorizationResult create(OAuth2AuthorizeRequest request, String owner, IOAuth2Service provider) {
        Instant now = clock.instant();
        sessions.entrySet().removeIf(entry -> !entry.getValue().expiresAt().isAfter(now));
        String url = provider.generateAuthorizationUrl(request.getClientId(), request.getClientSecret(),
                "baidu-netdisk".equals(request.getType()) ? "oob" : request.getRedirectUri());
        Map<String, String> query = queryParameters(URI.create(url).getRawQuery());
        // 复用提供方对内置应用参数的解析，旧 state 仅在服务端解包，发给浏览器前替换为随机值。
        String clientId = query.get("client_id");
        String redirectUri = query.get("redirect_uri");
        String packed = Base64.decodeStr(query.get("state"));
        String prefix = clientId + "::";
        String suffix = "::" + redirectUri;
        if (clientId == null || clientId.isBlank() || redirectUri == null || redirectUri.isBlank()
                || !packed.startsWith(prefix) || !packed.endsWith(suffix)
                || packed.length() <= prefix.length() + suffix.length()) {
            throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "应用配置不完整，请检查应用凭据和回调地址");
        }
        String clientSecret = packed.substring(prefix.length(), packed.length() - suffix.length());
        if (!"baidu-netdisk".equals(request.getType())) {
            try {
                URI redirect = URI.create(redirectUri);
                if (!("http".equalsIgnoreCase(redirect.getScheme()) || "https".equalsIgnoreCase(redirect.getScheme()))
                        || redirect.getHost() == null || redirect.getUserInfo() != null || redirect.getFragment() != null) {
                    throw new IllegalArgumentException();
                }
            } catch (IllegalArgumentException e) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "请填写有效的 HTTP 或 HTTPS 回调地址");
            }
        }
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String state = STATE_PREFIX + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        sessions.put(state, new Session(owner, request.getType(), clientId, clientSecret, redirectUri, now.plusSeconds(600)));
        String authorizationUrl = url.replaceFirst("([?&])state=[^&]*", "$1state=" + state);
        return new OAuth2AuthorizationResult(authorizationUrl, state, redirectUri);
    }

    public AuthorizationCode consume(String state, String type, String owner, String callback) {
        Session session = sessions.get(state);
        if (session == null || !session.expiresAt().isAfter(clock.instant())) {
            if (session != null) sessions.remove(state, session);
            throw invalidSession();
        }
        if (!Objects.equals(session.owner(), owner) || !session.type().equals(type)) {
            throw invalidSession();
        }
        String code;
        if ("baidu-netdisk".equals(type)) {
            code = callback.trim();
            if (!code.matches("[A-Za-z0-9]+")) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "请粘贴百度结果页中由字母和数字组成的授权码");
            }
        } else {
            URI actual;
            URI expected;
            try {
                actual = URI.create(callback.trim());
                expected = URI.create(session.redirectUri());
            } catch (IllegalArgumentException e) {
                throw new BizException(ErrorCode.BIZ_OAUTH2_CALLBACK_URL_INVALID);
            }
            Map<String, String> query = queryParameters(actual.getRawQuery());
            if (!state.equals(query.get("state"))) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "这不是本次授权的结果，请重新复制回调地址");
            }
            if (!sameAddress(actual, expected) || !query.entrySet().containsAll(queryParameters(expected.getRawQuery()).entrySet())) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "回调地址与本次授权配置不一致");
            }
            if (query.containsKey("error")) {
                throw new BizException(ErrorCode.BIZ_BAD_REQUEST, "授权失败: " + query.get("error"));
            }
            code = query.get("code");
            if (code == null || code.isBlank()) {
                throw new BizException(ErrorCode.BIZ_OAUTH2_CALLBACK_URL_INVALID);
            }
        }
        if (!sessions.remove(state, session)) throw invalidSession();
        return new AuthorizationCode(code, session.clientId(), session.clientSecret(), session.redirectUri());
    }

    public static boolean isPasteState(String state) {
        return state != null && state.startsWith(STATE_PREFIX);
    }

    private static boolean sameAddress(URI actual, URI expected) {
        // 浏览器将末尾单独的 # 视为空片段；仅忽略这种形式，带内容的片段仍拒绝。
        return actual.getUserInfo() == null && (actual.getFragment() == null || actual.getFragment().isEmpty())
                && expected.getScheme().equalsIgnoreCase(actual.getScheme())
                && expected.getHost().equalsIgnoreCase(actual.getHost())
                && port(actual) == port(expected) && Objects.equals(actual.getPath(), expected.getPath());
    }

    private static int port(URI uri) {
        return uri.getPort() >= 0 ? uri.getPort() : ("https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80);
    }

    private static Map<String, String> queryParameters(String query) {
        Map<String, String> result = new LinkedHashMap<>();
        if (query == null || query.isEmpty()) return result;
        try {
            for (String item : query.split("&")) {
                String[] pair = item.split("=", 2);
                String name = URLDecoder.decode(pair[0], StandardCharsets.UTF_8);
                String value = pair.length == 2 ? URLDecoder.decode(pair[1], StandardCharsets.UTF_8) : "";
                if (result.putIfAbsent(name, value) != null) {
                    throw new BizException(ErrorCode.BIZ_OAUTH2_CALLBACK_URL_INVALID);
                }
            }
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.BIZ_OAUTH2_CALLBACK_URL_INVALID);
        }
        return result;
    }

    private static BizException invalidSession() {
        return new BizException(ErrorCode.BIZ_BAD_REQUEST, "授权会话已失效或已提交，请重新授权");
    }

    private record Session(String owner, String type, String clientId, String clientSecret, String redirectUri, Instant expiresAt) {

    }

    public record AuthorizationCode(String code, String clientId, String clientSecret, String redirectUri) {

    }

}