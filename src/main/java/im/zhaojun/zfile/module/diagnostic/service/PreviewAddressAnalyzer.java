package im.zhaojun.zfile.module.diagnostic.service;

import im.zhaojun.zfile.module.diagnostic.model.enums.DiagnosticStatus;
import im.zhaojun.zfile.module.diagnostic.service.PreviewReverseAccessProbe.ReverseAccessResult;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.UrlUtils;
import org.springframework.stereotype.Component;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * 分析预览服务与 ZFile 的双向访问及协议混用风险。
 * DNS 解析仅代表 ZFile 服务器视角，不能替代外部连通性实测。
 *
 * @author zhaojun
 */
@Component
public class PreviewAddressAnalyzer {

    /**
     * 分析预览服务与 ZFile 后端地址的双向访问风险。
     *
     * @param   serviceName
     *          预览服务名称
     * @param   serviceUrl
     *          预览服务地址
     * @param   backendUrl
     *          ZFile 有效后端地址
     * @param   browserOrigin
     *          管理员浏览器访问来源
     * @param   alwaysRequiresBackend
     *          预览服务是否始终需要回调 ZFile；OnlyOffice 为 true，kkFileView 仅在文件 URL 指向 ZFile 时需要
     * @return  地址拓扑分析结果
     */
    public PreviewAddressAssessment assess(String serviceName, String serviceUrl,
                                            String backendUrl, String browserOrigin,
                                            boolean alwaysRequiresBackend) {
        AddressInfo service = analyze(serviceUrl);
        AddressInfo backend = analyze(backendUrl);
        AddressInfo browser = analyze(browserOrigin);

        if (!service.valid()) {
            return new PreviewAddressAssessment(DiagnosticStatus.FAILED,
                    serviceName + " 地址不是有效的 HTTP/HTTPS URL", service, backend, browser);
        }
        if (!backend.valid()) {
            return new PreviewAddressAssessment(DiagnosticStatus.FAILED,
                    "ZFile 有效后端地址不是完整的 HTTP/HTTPS URL，无法生成可靠的文件下载或回调地址",
                    service, backend, browser);
        }
        if (backend.scope() == AddressScope.LOOPBACK && service.scope() == AddressScope.LOOPBACK) {
            return new PreviewAddressAssessment(DiagnosticStatus.WARNING,
                    "ZFile 与 " + serviceName + " 均使用环回地址；仅在同一主机且同一网络命名空间时可互通",
                    service, backend, browser);
        }
        if (backend.scope() == AddressScope.LOOPBACK) {
            return new PreviewAddressAssessment(alwaysRequiresBackend
                    ? DiagnosticStatus.FAILED : DiagnosticStatus.WARNING,
                    buildPrivateBackendMessage(serviceName, "环回地址", alwaysRequiresBackend),
                    service, backend, browser);
        }
        if (service.scope() == AddressScope.LOOPBACK) {
            return new PreviewAddressAssessment(DiagnosticStatus.WARNING,
                    serviceName + " 配置为环回地址；浏览器、ZFile 与预览服务不在同一网络命名空间时将无法访问",
                    service, backend, browser);
        }
        if (service.scope() == AddressScope.UNKNOWN || service.scope() == AddressScope.MIXED) {
            return new PreviewAddressAssessment(DiagnosticStatus.WARNING,
                    "无法确定 " + serviceName + " 地址的网络作用域，请检查服务域名解析和访问路径",
                    service, backend, browser);
        }
        if (backend.literalHost() && backend.scope() == AddressScope.PRIVATE
                && service.scope() == AddressScope.PUBLIC) {
            return new PreviewAddressAssessment(alwaysRequiresBackend
                    ? DiagnosticStatus.FAILED : DiagnosticStatus.WARNING,
                    buildPrivateBackendMessage(serviceName, "局域网 IP", alwaysRequiresBackend),
                    service, backend, browser);
        }
        if (backend.scope() == AddressScope.PRIVATE && service.scope() == AddressScope.PUBLIC) {
            return new PreviewAddressAssessment(DiagnosticStatus.WARNING,
                    "ZFile 域名在当前服务器解析为内网地址，而 " + serviceName
                            + " 为公网服务；需确认公网 DNS 是否将 ZFile 域名解析到可访问地址",
                    service, backend, browser);
        }
        if (backend.scope() == AddressScope.PRIVATE) {
            return new PreviewAddressAssessment(DiagnosticStatus.WARNING,
                    "ZFile 使用内网地址，需确认 " + serviceName + " 与 ZFile 位于可互通的局域网或容器网络",
                    service, backend, browser);
        }
        if (service.scope() == AddressScope.PRIVATE && browser.scope() == AddressScope.PUBLIC) {
            return new PreviewAddressAssessment(DiagnosticStatus.WARNING,
                    serviceName + " 使用内网地址，通过公网访问 ZFile 的浏览器可能无法加载该服务",
                    service, backend, browser);
        }
        if (browser.valid() && "https".equalsIgnoreCase(browser.scheme())
                && "http".equalsIgnoreCase(service.scheme())) {
            return new PreviewAddressAssessment(DiagnosticStatus.WARNING,
                    "管理员通过 HTTPS 访问 ZFile，但 " + serviceName
                            + " 使用 HTTP，浏览器可能阻止混合内容加载",
                    service, backend, browser);
        }
        if (backend.scope() == AddressScope.UNKNOWN || backend.scope() == AddressScope.MIXED) {
            return new PreviewAddressAssessment(DiagnosticStatus.WARNING,
                    "无法确定 ZFile 地址的公网可达性，请结合反向代理和公网 DNS 配置确认 "
                            + serviceName + " 能访问该地址",
                    service, backend, browser);
        }
        return new PreviewAddressAssessment(DiagnosticStatus.HEALTHY,
                "地址结构未发现明显风险；该结论不等同于预览服务已完成真实反向拉取",
                service, backend, browser);
    }

    /**
     * 合并静态地址分析与反向访问实测结果。
     *
     * @param   assessment
     *          静态地址分析结果
     * @param   probeResult
     *          反向访问实测结果，未执行实测时为 null
     * @param   alwaysRequiresBackend
     *          预览服务是否始终需要反向访问 ZFile
     * @return  合并后的诊断状态
     */
    public DiagnosticStatus resolveStatus(PreviewAddressAssessment assessment,
                                           ReverseAccessResult probeResult,
                                           boolean alwaysRequiresBackend) {
        if (probeResult == null) {
            return assessment.status();
        }
        return switch (probeResult.outcome()) {
            // 实测通过是网络可达的直接证据，可覆盖静态分析的悲观推断。
            case CONFIRMED -> DiagnosticStatus.HEALTHY;
            case REJECTED -> alwaysRequiresBackend ? DiagnosticStatus.FAILED : DiagnosticStatus.WARNING;
            // 未观察到回连也无明确失败信号时，保留静态风险，并将正常结论降级为待确认。
            case INCONCLUSIVE -> assessment.status() == DiagnosticStatus.HEALTHY
                    ? DiagnosticStatus.WARNING : assessment.status();
            case UNAVAILABLE -> assessment.status();
        };
    }

    /**
     * 解析 HTTP/HTTPS 地址并判断地址作用域。
     *
     * @param   rawUrl
     *          待分析地址
     * @return  地址信息
     */
    public AddressInfo analyze(String rawUrl) {
        if (StringUtils.isBlank(rawUrl)) {
            return AddressInfo.invalid(rawUrl);
        }
        URI uri = UrlUtils.parseHttpUri(rawUrl.trim());
        if (uri == null) {
            return AddressInfo.invalid(rawUrl);
        }
        String scheme = uri.getScheme();
        String host = uri.getHost();
        String normalizedHost = host.toLowerCase(Locale.ROOT);
        boolean literalHost = isLiteralHost(normalizedHost);
        if (isLoopbackHostname(normalizedHost)) {
            return new AddressInfo(true, scheme, host, literalHost,
                    AddressScope.LOOPBACK, host);
        }
        if (isPrivateHostname(normalizedHost)) {
            return new AddressInfo(true, scheme, host, literalHost,
                    AddressScope.PRIVATE, host);
        }
        try {
            InetAddress[] addresses = InetAddress.getAllByName(host);
            AddressScope scope = resolveScope(addresses);
            String resolvedAddresses = Arrays.stream(addresses)
                    .map(InetAddress::getHostAddress)
                    .distinct()
                    .limit(6)
                    .collect(Collectors.joining(", "));
            return new AddressInfo(true, scheme, host, literalHost, scope, resolvedAddresses);
        } catch (Exception e) {
            return new AddressInfo(true, scheme, host, literalHost, AddressScope.UNKNOWN, null);
        }
    }

    private AddressScope resolveScope(InetAddress[] addresses) {
        boolean hasLoopback = false;
        boolean hasPrivate = false;
        boolean hasPublic = false;
        for (InetAddress address : addresses) {
            if (address.isLoopbackAddress() || address.isAnyLocalAddress()) {
                hasLoopback = true;
            } else if (isPrivateAddress(address)) {
                hasPrivate = true;
            } else {
                hasPublic = true;
            }
        }
        int scopeCount = (hasLoopback ? 1 : 0) + (hasPrivate ? 1 : 0) + (hasPublic ? 1 : 0);
        if (scopeCount > 1) {
            return AddressScope.MIXED;
        }
        if (hasLoopback) {
            return AddressScope.LOOPBACK;
        }
        if (hasPrivate) {
            return AddressScope.PRIVATE;
        }
        if (hasPublic) {
            return AddressScope.PUBLIC;
        }
        return AddressScope.UNKNOWN;
    }

    private boolean isPrivateAddress(InetAddress address) {
        if (address.isSiteLocalAddress() || address.isLinkLocalAddress()) {
            return true;
        }
        byte[] bytes = address.getAddress();
        if (address instanceof Inet4Address) {
            int first = bytes[0] & 0xff;
            int second = bytes[1] & 0xff;
            return first == 100 && second >= 64 && second <= 127;
        }
        if (address instanceof Inet6Address) {
            int first = bytes[0] & 0xff;
            return (first & 0xfe) == 0xfc;
        }
        return false;
    }

    private boolean isLiteralHost(String host) {
        return host.contains(":") || host.matches("\\d{1,3}(?:\\.\\d{1,3}){3}");
    }

    private boolean isLoopbackHostname(String host) {
        return "localhost".equals(host)
                || host.endsWith(".localhost");
    }

    private boolean isPrivateHostname(String host) {
        return host.endsWith(".local") || "host.docker.internal".equals(host);
    }

    private String buildPrivateBackendMessage(String serviceName, String addressType,
                                              boolean alwaysRequiresBackend) {
        if (alwaysRequiresBackend) {
            return "ZFile 对外地址为" + addressType + "，" + serviceName
                    + " 无法从公网反向拉取文件或回调 ZFile";
        }
        return "ZFile 对外地址为" + addressType + "；使用本地存储或 ZFile 代理下载地址的文件无法被 "
                + serviceName + " 从公网拉取，云存储公网直链不受此项影响";
    }

    /**
     * 地址作用域。
     */
    public enum AddressScope {

        LOOPBACK,

        PRIVATE,

        PUBLIC,

        MIXED,

        UNKNOWN

    }

    /**
     * 地址分析信息。
     *
     * @param   valid
     *          是否为有效 HTTP/HTTPS 地址
     * @param   scheme
     *          协议
     * @param   host
     *          主机名
     * @param   literalHost
     *          主机是否为 IP 字面量
     * @param   scope
     *          地址作用域
     * @param   resolvedAddresses
     *          ZFile 服务器视角的解析地址，原样保留以便核对 DNS 结果；去重后最多 6 个，以逗号分隔。
     *          环回或内网主机名不做解析，直接为主机名；解析失败或地址无效时为 null
     */
    public record AddressInfo(boolean valid, String scheme, String host, boolean literalHost,
                              AddressScope scope, String resolvedAddresses) {

        private static AddressInfo invalid(String rawUrl) {
            return new AddressInfo(false, null, rawUrl, false, AddressScope.UNKNOWN, null);
        }
    }

    /**
     * 预览地址拓扑分析结果。
     *
     * @param   status
     *          诊断状态
     * @param   message
     *          诊断摘要
     * @param   service
     *          预览服务地址信息
     * @param   backend
     *          ZFile 后端地址信息
     * @param   browser
     *          浏览器访问地址信息
     */
    public record PreviewAddressAssessment(DiagnosticStatus status, String message,
                                           AddressInfo service, AddressInfo backend,
                                           AddressInfo browser) {
    }

}