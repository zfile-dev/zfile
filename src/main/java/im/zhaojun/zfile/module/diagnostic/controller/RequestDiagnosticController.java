package im.zhaojun.zfile.module.diagnostic.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckRole;
import cn.hutool.extra.servlet.JakartaServletUtil;
import im.zhaojun.zfile.core.util.AjaxJson;
import im.zhaojun.zfile.core.util.ClientIpUtils;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.core.util.RequestHolder;
import im.zhaojun.zfile.module.diagnostic.model.request.InspectClientIpRequest;
import im.zhaojun.zfile.module.diagnostic.model.result.ClientIpInspectionResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * @author zhaojun
 */
@Tag(name = "IP 地址辅助 Controller")
@Slf4j
@SaCheckLogin
@SaCheckRole("admin")
@RequestMapping("/api/admin")
@RestController
public class RequestDiagnosticController {

    private final HttpServletRequest httpServletRequest;

    public RequestDiagnosticController(HttpServletRequest httpServletRequest) {
        this.httpServletRequest = httpServletRequest;
    }

    @GetMapping("clientIp")
    @Operation(summary = "获取客户端IP", description ="获取当前请求的客户端IP地址")
    public AjaxJson<String> clientIp() {
        String clientIp = ClientIpUtils.getClientIp(httpServletRequest);
        return AjaxJson.getSuccessData(clientIp);
    }

    /**
     * 使用候选配置检查当前请求的客户端 IP 识别过程，不修改运行时配置.
     *
     * @param   request
     *          候选客户端 IP 识别配置
     * @return  当前请求的识别详情
     */
    @PostMapping("clientIp/inspect")
    @Operation(summary = "检查客户端 IP 识别配置", description = "展示当前请求在候选配置下的识别过程和结果")
    public AjaxJson<ClientIpInspectionResult> inspectClientIp(
            @RequestBody(required = false) InspectClientIpRequest request) {
        String headers = request == null ? null : request.getCustomClientIpHeaders();
        String trustedProxyCidrs = request == null ? null : request.getTrustedProxyCidrs();
        ClientIpUtils.ClientIpInspection inspection =
                ClientIpUtils.inspect(httpServletRequest, headers, trustedProxyCidrs);

        List<ClientIpInspectionResult.ClientIpHeaderInspectionResult> headerResults = inspection.headers().stream()
                .map(header -> new ClientIpInspectionResult.ClientIpHeaderInspectionResult(
                        header.headerName(), header.present(), header.clientIp(), header.selected()))
                .toList();
        ClientIpInspectionResult result = new ClientIpInspectionResult(
                inspection.remoteAddress(),
                inspection.trustedProxy(),
                inspection.forwardedAddress(),
                inspection.matchedHeader(),
                inspection.clientIp(),
                headerResults);
        return AjaxJson.getSuccessData(result);
    }

    @GetMapping("serverAddress")
    @Operation(summary = "获取服务器地址", description = "获取当前请求的服务器地址(如果是反向代理过，可能获取到的是反向代理服务器的地址)")
    public AjaxJson<String> serverAddress() {
        return AjaxJson.getSuccessData(RequestHolder.getRequestServerAddress());
    }

    @GetMapping("headers")
    @Operation(summary = "获取 Headers", description = "获取服务器接收到的请求头信息，可用于排查反向代理配置问题")
    public AjaxJson<String> headers() {
        Map<String, List<String>> headersMap = JakartaServletUtil.getHeadersMap(httpServletRequest);
        Map<String, String> singleValueHeaderMap = headersMap.entrySet().stream()
                .collect(Collectors.toMap(
                        Map.Entry::getKey,
                        entry -> String.join(",", entry.getValue())
                ));
        return AjaxJson.getSuccessData(JsonUtil.toPrettyJson(singleValueHeaderMap));
    }

}