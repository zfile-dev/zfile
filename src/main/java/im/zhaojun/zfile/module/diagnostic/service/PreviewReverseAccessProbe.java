package im.zhaojun.zfile.module.diagnostic.service;

import cn.hutool.jwt.JWTUtil;
import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.core.net.rest.manager.RestClientHandle;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupport;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 通过预览服务实际取用探测文件验证反向访问。每次使用独立缓存键，避免命中旧内容而跳过请求。
 *
 * @author zhaojun
 */
@Slf4j
@Service
public class PreviewReverseAccessProbe {

    private static final int CONNECT_TIMEOUT_SECONDS = 5;

    private static final int READ_TIMEOUT_SECONDS = 10;

    /** 预览服务响应后的额外等待窗口，容忍下载在其请求线程之外异步完成的实现 */
    private static final long GRACE_MILLIS = 1500;

    private static final long GRACE_POLL_MILLIS = 100;

    private static final String PROBE_PATH = "/api/diagnostic/probe/";

    private static final String CONVERT_PATH = "/ConvertService.ashx";

    private static final String ONLINE_PREVIEW_PATH = "/onlinePreview";

    /** OnlyOffice 转换接口错误码：下载待转换文件失败，即反向访问不通的确证 */
    private static final int ONLYOFFICE_ERROR_DOWNLOAD_FAILED = -4;

    private final DiagnosticProbeTokenService diagnosticProbeTokenService;

    public PreviewReverseAccessProbe(DiagnosticProbeTokenService diagnosticProbeTokenService) {
        this.diagnosticProbeTokenService = diagnosticProbeTokenService;
    }

    /**
     * 通过 OnlyOffice 转换接口触发下载，实测其能否反向访问 ZFile。
     * 响应包含 error=-4 时已有明确的下载失败信号，无需再等待回连窗口。
     *
     * @param   serviceUrl
     *          OnlyOffice 服务地址
     * @param   secret
     *          OnlyOffice JWT 密钥，未启用时可为空
     * @param   backendAddress
     *          ZFile 有效后端地址
     * @return  反向访问实测结论
     */
    public ReverseAccessResult probeOnlyOffice(String serviceUrl, String secret, String backendAddress) {
        String token = diagnosticProbeTokenService.issue();
        long start = System.currentTimeMillis();
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("async", false);
            payload.put("filetype", "txt");
            payload.put("outputtype", "docx");
            payload.put("key", token);
            payload.put("title", token + ".txt");
            payload.put("url", probeUrl(backendAddress, token));

            Map<String, Object> body = new LinkedHashMap<>(payload);
            if (StringUtils.isNotBlank(secret)) {
                body.put("token", JWTUtil.createToken(payload, secret.getBytes(StandardCharsets.UTF_8)));
            }

            String raw = newHandle().getRestClient()
                    .post()
                    .uri(URI.create(trimTrailingSlash(serviceUrl) + CONVERT_PATH))
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);

            ObjectNode response = StringUtils.isBlank(raw) ? null : JsonUtil.parseObjectNode(raw);
            int error = response != null && response.has("error") ? response.get("error").asInt(0) : 0;
            return resolve(token, start, error == ONLYOFFICE_ERROR_DOWNLOAD_FAILED
                    ? "OnlyOffice 明确报告无法下载 ZFile 上的文件(error -4)"
                    : null);
        } catch (Exception e) {
            return abort(token, start, e, "OnlyOffice");
        }
    }

    /**
     * 通过 kkFileView 在线预览接口触发下载，实测其能否反向访问 ZFile。
     * 部分版本异步下载，探测窗口内未回连时仅判定为无法确认。
     *
     * @param   serviceUrl
     *          kkFileView 服务地址
     * @param   accessKey
     *          实例访问密钥，未启用时可为空
     * @param   backendAddress
     *          ZFile 有效后端地址
     * @return  反向访问实测结论
     */
    public ReverseAccessResult probeKkFileView(String serviceUrl, String accessKey, String backendAddress) {
        String token = diagnosticProbeTokenService.issue();
        long start = System.currentTimeMillis();
        try {
            String fileUrl = probeUrl(backendAddress, token) + "?fullfilename=" + token + ".txt";
            String encoded = Base64.getEncoder().encodeToString(fileUrl.getBytes(StandardCharsets.UTF_8));
            String previewUrl = trimTrailingSlash(serviceUrl) + ONLINE_PREVIEW_PATH
                    + "?url=" + URLEncoder.encode(encoded, StandardCharsets.UTF_8);
            if (StringUtils.isNotEmpty(accessKey)) {
                previewUrl += "&key=" + URLEncoder.encode(accessKey, StandardCharsets.UTF_8);
            }

            newHandle().getRestClient()
                    .get()
                    .uri(URI.create(previewUrl))
                    .retrieve()
                    .toBodilessEntity();

            return resolve(token, start, null);
        } catch (Exception e) {
            return abort(token, start, e, "kkFileView");
        }
    }

    /**
     * 等待宽限窗口后判定探测结论。
     *
     * @param   token
     *          探测令牌
     * @param   start
     *          探测开始时间戳
     * @param   rejectedReason
     *          预览服务明确报告的下载失败原因，无明确失败信号时为 null
     * @return  反向访问实测结论
     */
    private ReverseAccessResult resolve(String token, long start, String rejectedReason) {
        // 已拿到明确的下载失败信号时无需再等待宽限窗口
        DiagnosticProbeTokenService.ProbeToken probeToken = rejectedReason == null
                ? awaitHit(token) : diagnosticProbeTokenService.revoke(token);
        long cost = System.currentTimeMillis() - start;
        if (probeToken.isHit()) {
            return new ReverseAccessResult(ReverseAccessOutcome.CONFIRMED,
                    "已实测确认预览服务可反向访问 ZFile", probeToken.getSourceAddress(), cost);
        }
        if (rejectedReason != null) {
            return new ReverseAccessResult(ReverseAccessOutcome.REJECTED, rejectedReason, null, cost);
        }
        return new ReverseAccessResult(ReverseAccessOutcome.INCONCLUSIVE,
                "预览服务未在探测窗口内回连 ZFile", null, cost);
    }

    private ReverseAccessResult abort(String token, long start, Exception e, String serviceName) {
        DiagnosticProbeTokenService.ProbeToken probeToken = diagnosticProbeTokenService.revoke(token);
        long cost = System.currentTimeMillis() - start;
        // 请求本身失败但令牌已被取用, 说明反向访问是通的, 失败发生在后续环节
        if (probeToken.isHit()) {
            return new ReverseAccessResult(ReverseAccessOutcome.CONFIRMED,
                    "已实测确认预览服务可反向访问 ZFile", probeToken.getSourceAddress(), cost);
        }
        String reason = e.getMessage();
        if (reason != null) {
            reason = reason.replaceAll("([?&]key=)[^&\\s\"<>]+", "$1***");
        }
        log.warn("反向访问实测未能完成, service={}, reason={}", serviceName, reason);
        return new ReverseAccessResult(ReverseAccessOutcome.UNAVAILABLE,
                "未能驱动预览服务发起回连，无法实测反向访问", null, cost);
    }

    /**
     * 在宽限窗口内轮询令牌命中情况，命中后立即返回。
     *
     * @param   token
     *          探测令牌
     * @return  注销后的令牌状态
     */
    private DiagnosticProbeTokenService.ProbeToken awaitHit(String token) {
        long deadline = System.currentTimeMillis() + GRACE_MILLIS;
        while (true) {
            DiagnosticProbeTokenService.ProbeToken snapshot = diagnosticProbeTokenService.peek(token);
            if (snapshot == null || snapshot.isHit() || System.currentTimeMillis() >= deadline) {
                break;
            }
            try {
                Thread.sleep(GRACE_POLL_MILLIS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        return diagnosticProbeTokenService.revoke(token);
    }

    private String probeUrl(String backendAddress, String token) {
        return trimTrailingSlash(backendAddress) + PROBE_PATH + token;
    }

    private String trimTrailingSlash(String url) {
        return url == null ? null : StringUtils.trimEndSlashes(url.trim());
    }

    private RestClientHandle newHandle() {
        return RestClientSupport.createHandle(builder -> builder
                .connectTimeout(Duration.ofSeconds(CONNECT_TIMEOUT_SECONDS))
                .readTimeout(Duration.ofSeconds(READ_TIMEOUT_SECONDS))
                .followRedirects(true));
    }

    /**
     * 反向访问实测结论。
     *
     * @param   outcome
     *          实测结果
     * @param   message
     *          结论说明
     * @param   sourceAddress
     *          预览服务回连时的来源地址，未命中时为 null
     * @param   costMs
     *          实测耗时
     */
    public record ReverseAccessResult(ReverseAccessOutcome outcome, String message,
                                      String sourceAddress, long costMs) {
    }

    /**
     * 反向访问实测结果。
     */
    public enum ReverseAccessOutcome {

        /** 预览服务确实取走了探测文件，反向访问通畅。 */
        CONFIRMED,

        /** 预览服务明确报告无法下载 ZFile 上的文件，反向访问不通。 */
        REJECTED,

        /** 未观察到回连，但预览服务也未给出明确失败信号。 */
        INCONCLUSIVE,

        /** 未能驱动预览服务发起回连，本次无法实测。 */
        UNAVAILABLE

    }

}