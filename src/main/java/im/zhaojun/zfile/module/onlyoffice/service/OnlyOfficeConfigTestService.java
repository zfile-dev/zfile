package im.zhaojun.zfile.module.onlyoffice.service;

import cn.hutool.core.util.StrUtil;
import cn.hutool.jwt.JWTUtil;
import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.core.net.rest.manager.RestClientHandle;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupport;
import im.zhaojun.zfile.core.util.ExceptionMessageUtils;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.UrlUtils;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.onlyoffice.model.result.OnlyOfficeConfigTestResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

/**
 * 检测 DocumentServer 连通性、JWT 是否启用及密钥是否正确；未配置 Secret 时只检测连通性与健康状态。
 *
 * @author zhaojun
 */
@Slf4j
@Service
public class OnlyOfficeConfigTestService {

    /** 连接超时(秒)。 */
    private static final int CONNECT_TIMEOUT_SECONDS = 5;

    /** 读取超时(秒)。 */
    private static final int READ_TIMEOUT_SECONDS = 8;

    /** 健康检查端点。 */
    private static final String HEALTHCHECK_PATH = "/healthcheck";

    /** Command Service 端点（旧路径，7.x~8.x 全兼容）。 */
    private static final String COMMAND_PATH = "/coauthoring/CommandService.ashx";

    /**
     * 测试 OnlyOffice 服务地址连通性与 Secret 是否匹配。
     *
     * @param   onlyOfficeUrl
     *          OnlyOffice DocumentServer 服务地址
     *
     * @param   onlyOfficeSecret
     *          OnlyOffice Secret, 为空则仅校验地址连通
     *
     * @return  测试结果
     */
    public OnlyOfficeConfigTestResult test(String onlyOfficeUrl, String onlyOfficeSecret) {
        long start = System.currentTimeMillis();

        String baseUrl = normalizeBaseUrl(onlyOfficeUrl);
        if (baseUrl == null) {
            String message = StrUtil.isBlank(onlyOfficeUrl) ? "服务地址为空" : "服务地址格式不正确";
            return OnlyOfficeConfigTestResult.unreachable(message, 0)
                    .withSuggestion("填写完整地址，以 http:// 或 https:// 开头");
        }

        HealthCheckOutcome health = doHealthCheck(baseUrl);
        if (!health.reachable()) {
            return OnlyOfficeConfigTestResult.unreachable(health.message(), cost(start))
                    .withSuggestion(health.suggestion());
        }

        // 未配置 Secret：仅返回地址连通结果，跳过密钥校验
        if (StrUtil.isBlank(onlyOfficeSecret)) {
            String message = health.healthy() ? "连接成功，未填写安全密钥，只能预览" : health.message();
            return OnlyOfficeConfigTestResult.urlOnly(health.healthy(), message, cost(start))
                    .withSuggestion(health.suggestion());
        }

        OnlyOfficeConfigTestResult result = doVersionCommand(baseUrl, onlyOfficeSecret, health.healthy(), start);
        if (health.healthy() || health.suggestion() == null || health.message().equals(result.getMessage())) {
            return result;
        }
        String suggestion = result.getSuggestion();
        return result.withSuggestion(suggestion == null ? health.suggestion() : suggestion + "。另外，" + health.suggestion());
    }

    /**
     * 规整服务地址：去首尾空白与末尾斜杠，并校验为合法 http(s) URL。
     *
     * @param   url
     *          原始地址
     *
     * @return  规整后的 baseUrl; 非法返回 {@code null}
     */
    private String normalizeBaseUrl(String url) {
        if (StrUtil.isBlank(url)) {
            return null;
        }
        String trimmed = StringUtils.trimEndSlashes(url.trim());
        return UrlUtils.parseHttpUri(trimmed) == null ? null : trimmed;
    }

    /**
     * 探活：{@code GET {baseUrl}/healthcheck}。
     *
     * @param   baseUrl
     *          规整后的服务地址
     *
     * @return  探活结果（是否可达、是否健康、说明）
     */
    private HealthCheckOutcome doHealthCheck(String baseUrl) {
        String url = baseUrl + HEALTHCHECK_PATH;
        try {
            String body = newHandle().getRestClient()
                    .get()
                    .uri(URI.create(url))
                    .retrieve()
                    .body(String.class);
            boolean healthy = body != null && "true".equalsIgnoreCase(body.trim());
            return healthy
                    ? new HealthCheckOutcome(true, true, null, null)
                    : new HealthCheckOutcome(true, false, "OnlyOffice 自检没有通过",
                            "/healthcheck 未返回 true，服务可能还在启动，稍后重试，或确认该地址是 OnlyOffice");
        } catch (RestClientResponseException e) {
            // 拿到 HTTP 响应(4xx/5xx)：地址可达但非健康(可能路径错误或地址非 OnlyOffice)
            return new HealthCheckOutcome(true, false, "该地址可能不是 OnlyOffice",
                    "/healthcheck 返回 HTTP " + e.getStatusCode().value() + "，确认地址指向 OnlyOffice 的根路径");
        } catch (ResourceAccessException e) {
            String reason = ExceptionMessageUtils.rootCauseSummary(e);
            log.warn("OnlyOffice 配置测试: healthcheck 连接失败, host={}, reason={}", safeHost(baseUrl), reason);
            return new HealthCheckOutcome(false, false, "ZFile 服务器连不上该地址",
                    "原因：" + reason + "。确认地址和端口正确，且 ZFile 服务器能访问到它");
        } catch (Exception e) {
            String reason = ExceptionMessageUtils.rootCauseSummary(e);
            log.warn("OnlyOffice 配置测试: healthcheck 异常, host={}, reason={}", safeHost(baseUrl), reason);
            return new HealthCheckOutcome(false, false, "检测服务地址时出错", "原因：" + reason);
        }
    }

    /**
     * 密钥校验：{@code POST {baseUrl}/coauthoring/CommandService.ashx} 执行 version 命令。
     *
     * @param   baseUrl
     *          规整后的服务地址
     *
     * @param   secret
     *          OnlyOffice Secret
     *
     * @param   dsHealthy
     *          healthcheck 是否返回 true（透传进结果）
     *
     * @param   start
     *          整体测试起始时间戳(毫秒)
     *
     * @return  测试结果
     */
    private OnlyOfficeConfigTestResult doVersionCommand(String baseUrl, String secret, boolean dsHealthy, long start) {
        String url = baseUrl + COMMAND_PATH;
        try {
            CommandResponse probe = requestVersion(url, null);
            if (probe.error() == 0) {
                String message = "OnlyOffice 未开启 JWT，在线编辑后无法保存"
                        + (dsHealthy ? "" : "，且自检没有通过");
                return OnlyOfficeConfigTestResult.jwtDisabled(dsHealthy, probe.version(), message, cost(start))
                        .withSuggestion("在 OnlyOffice 开启 JWT 并使用同一个密钥（Docker 部署加环境变量 "
                                + "JWT_ENABLED=true 和 JWT_SECRET）；只需预览时，清空 ZFile 中填写的安全密钥");
            }
            if (probe.error() != 6) {
                return OnlyOfficeConfigTestResult.jwtProbeFailed(dsHealthy,
                        "无法判断 OnlyOffice 是否开启了 JWT", cost(start))
                        .withSuggestion("OnlyOffice 返回 error=" + probe.error() + "，确认服务地址和 OnlyOffice 版本");
            }
        } catch (RestClientResponseException e) {
            return OnlyOfficeConfigTestResult.jwtProbeFailed(dsHealthy, "该地址可能不是 OnlyOffice", cost(start))
                    .withSuggestion("密钥检测接口返回 HTTP " + e.getStatusCode().value()
                            + "，确认地址指向 OnlyOffice 的根路径");
        } catch (ResourceAccessException e) {
            String reason = ExceptionMessageUtils.rootCauseSummary(e);
            log.warn("OnlyOffice 配置测试: JWT 检测连接失败, host={}, reason={}", safeHost(baseUrl), reason);
            return OnlyOfficeConfigTestResult.jwtProbeFailed(dsHealthy, "密钥检测请求失败", cost(start))
                    .withSuggestion("原因：" + reason);
        } catch (Exception e) {
            String reason = ExceptionMessageUtils.rootCauseSummary(e);
            log.warn("OnlyOffice 配置测试: JWT 检测异常, host={}, reason={}", safeHost(baseUrl), reason);
            return OnlyOfficeConfigTestResult.jwtProbeFailed(dsHealthy, "密钥检测出错", cost(start))
                    .withSuggestion("原因：" + reason);
        }

        return validateSecret(url, secret, dsHealthy, start);
    }

    /**
     * 使用配置的 Secret 调用 {@code version} 命令。
     *
     * @param   url
     *          CommandService 地址
     *
     * @param   secret
     *          OnlyOffice Secret
     *
     * @param   dsHealthy
     *          healthcheck 是否返回 true
     *
     * @param   start
     *          整体测试起始时间戳(毫秒)
     *
     * @return  密钥校验结果
     */
    private OnlyOfficeConfigTestResult validateSecret(String url, String secret, boolean dsHealthy, long start) {
        String token = JWTUtil.createToken(Map.of("c", "version"), secret.getBytes(StandardCharsets.UTF_8));
        try {
            CommandResponse response = requestVersion(url, token);
            long cost = cost(start);
            return switch (response.error()) {
                case 0 -> {
                    String message = dsHealthy ? "连接成功，密钥正确" : "密钥正确，但 OnlyOffice 自检没有通过";
                    yield OnlyOfficeConfigTestResult.withSecret(dsHealthy, true, response.version(), message, cost);
                }
                case 6 -> OnlyOfficeConfigTestResult.withSecret(dsHealthy, false, null, "密钥不正确", cost)
                        .withSuggestion("ZFile 中填写的密钥与 OnlyOffice 的 JWT 密钥不一致，重新核对两端的密钥");
                case 7 -> OnlyOfficeConfigTestResult.withSecret(dsHealthy, false, null, "服务器时间不一致", cost)
                        .withSuggestion("OnlyOffice 和 ZFile 服务器的时间相差过大，校准两台服务器的时间");
                default -> OnlyOfficeConfigTestResult.withSecret(dsHealthy, false, null, "OnlyOffice 返回了异常结果", cost)
                        .withSuggestion("OnlyOffice 返回 error=" + response.error() + "，确认服务地址和 OnlyOffice 版本");
            };
        } catch (RestClientResponseException e) {
            return OnlyOfficeConfigTestResult.withSecret(dsHealthy, false, null, "该地址可能不是 OnlyOffice", cost(start))
                    .withSuggestion("密钥校验接口返回 HTTP " + e.getStatusCode().value()
                            + "，确认地址指向 OnlyOffice 的根路径");
        } catch (ResourceAccessException e) {
            String reason = ExceptionMessageUtils.rootCauseSummary(e);
            log.warn("OnlyOffice 配置测试: 密钥校验连接失败, host={}, reason={}", safeHost(url), reason);
            return OnlyOfficeConfigTestResult.withSecret(dsHealthy, false, null, "密钥校验请求失败", cost(start))
                    .withSuggestion("原因：" + reason);
        } catch (Exception e) {
            String reason = ExceptionMessageUtils.rootCauseSummary(e);
            log.warn("OnlyOffice 配置测试: 密钥校验异常, host={}, reason={}", safeHost(url), reason);
            return OnlyOfficeConfigTestResult.withSecret(dsHealthy, false, null, "密钥校验出错", cost(start))
                    .withSuggestion("原因：" + reason);
        }
    }

    /**
     * 调用 CommandService {@code version} 命令。
     *
     * @param   url
     *          CommandService 地址
     *
     * @param   token
     *          JWT; 为空时发送无 token 探针
     *
     * @return  CommandService 响应摘要
     */
    private CommandResponse requestVersion(String url, String token) {
        Map<String, String> body = StrUtil.isBlank(token)
                ? Map.of("c", "version")
                : Map.of("c", "version", "token", token);
        String raw = newHandle().getRestClient()
                .post()
                .uri(URI.create(url))
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(String.class);
        ObjectNode response = StrUtil.isBlank(raw) ? null : JsonUtil.parseObjectNode(raw);
        int error = response != null && response.has("error") ? response.get("error").asInt(-1) : -1;
        String version = response == null ? null : response.path("version").asText(null);
        return new CommandResponse(error, version);
    }

    /**
     * 创建短超时、不跟随重定向的 RestClient 句柄。
     *
     * @return  RestClient 句柄
     */
    private RestClientHandle newHandle() {
        return RestClientSupport.createHandle(builder -> builder
                .connectTimeout(Duration.ofSeconds(CONNECT_TIMEOUT_SECONDS))
                .readTimeout(Duration.ofSeconds(READ_TIMEOUT_SECONDS))
                .followRedirects(false));
    }

    /**
     * 计算自起始时间起的耗时。
     *
     * @param   start
     *          起始时间戳(毫秒)
     *
     * @return  耗时(毫秒)
     */
    private long cost(long start) {
        return System.currentTimeMillis() - start;
    }

    /**
     * 提取地址 host，仅用于日志（避免输出完整 URL）。
     *
     * @param   url
     *          地址
     *
     * @return  host; 解析失败返回 {@code "?"}
     */
    private String safeHost(String url) {
        return UrlUtils.safeHost(url, "?");
    }

    /**
     * healthcheck 探活结果。
     *
     * @param   reachable
     *          是否拿到任意 HTTP 响应(可达)
     *
     * @param   healthy
     *          healthcheck 是否返回 true(全链路健康)
     *
     * @param   message
     *          说明(健康时为 {@code null})
     *
     * @param   suggestion
     *          处理建议(健康时为 {@code null})
     */
    private record HealthCheckOutcome(boolean reachable, boolean healthy, String message, String suggestion) {
    }

    /**
     * CommandService 响应摘要。
     *
     * @param   error
     *          OnlyOffice 错误码
     *
     * @param   version
     *          DocumentServer 版本号, 可空
     */
    private record CommandResponse(int error, String version) {
    }

}