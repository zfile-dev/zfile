package im.zhaojun.zfile.core.util;

import im.zhaojun.zfile.core.exception.core.SystemException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;

/**
 * 仅当 TCP 对端命中可信代理规则时读取真实 IP 请求头，否则使用对端地址，防止伪造转发头。
 *
 * @author zhaojun
 */
public class ClientIpUtils {

    private static final String LEGACY_DEFAULT_HEADERS = String.join("\n",
            "CF-Connecting-IP",
            "EO-Connecting-IP",
            "True-Client-IP");

    private static final String EXPLICIT_DEFAULT_HEADERS = String.join("\n",
            "CF-Connecting-IP",
            "EO-Connecting-IP",
            "True-Client-IP",
            "X-Forwarded-For",
            "X-Real-IP",
            "Proxy-Client-IP",
            "WL-Proxy-Client-IP",
            "HTTP_CLIENT_IP",
            "HTTP_X_FORWARDED_FOR");

    /**
     * 推荐读取的客户端 IP 请求头。X-Forwarded-For 和 X-Real-IP 由反向代理追加或覆盖；CF-Connecting-IP 等 CDN
     * 专用请求头经过不处理它们的反向代理时会被原样转发，客户端可以自行填写，因此不在推荐列表中。
     */
    public static final String RECOMMENDED_HEADERS = String.join("\n", "X-Forwarded-For", "X-Real-IP");

    /**
     * 推荐的可信代理：本机、内网、CGNAT（Tailscale 等）和链路本地网段。部署在本机或内网的反向代理
     * （Nginx、Traefik、Docker 网桥等）从这些地址连接 ZFile，公网直连的请求不采信转发请求头，无法伪造 IP；
     * 内网客户端直连 ZFile 时仍可伪造。
     */
    public static final String RECOMMENDED_TRUSTED_PROXY_CIDRS = String.join("\n",
            "127.0.0.0/8",
            "::1/128",
            "10.0.0.0/8",
            "172.16.0.0/12",
            "192.168.0.0/16",
            "100.64.0.0/10",
            "169.254.0.0/16",
            "fc00::/7",
            "fe80::/10");

    /**
     * Cloudflare 回源网段，取自 https://www.cloudflare.com/ips/ 。经过 Cloudflare 时加入可信代理，
     * X-Forwarded-For 中 Cloudflare 节点之前的地址才会被识别为客户端 IP。
     */
    public static final String CLOUDFLARE_TRUSTED_PROXY_CIDRS = String.join("\n",
            "173.245.48.0/20",
            "103.21.244.0/22",
            "103.22.200.0/22",
            "103.31.4.0/22",
            "141.101.64.0/18",
            "108.162.192.0/18",
            "190.93.240.0/20",
            "188.114.96.0/20",
            "197.234.240.0/22",
            "198.41.128.0/17",
            "162.158.0.0/15",
            "104.16.0.0/13",
            "104.24.0.0/14",
            "172.64.0.0/13",
            "131.0.72.0/22",
            "2400:cb00::/32",
            "2606:4700::/32",
            "2803:f800::/32",
            "2405:b500::/32",
            "2405:8100::/32",
            "2a06:98c0::/29",
            "2c0f:f248::/32");

    private static final ClientIpConfig EMPTY_CONFIG = new ClientIpConfig(List.of(), List.of());

    private static volatile ClientIpConfig clientIpConfig = EMPTY_CONFIG;

    private ClientIpUtils() {
    }

    /**
     * 更新客户端 IP 识别配置.
     *
     * @param   headers
     *          按行配置的客户端真实 IP 请求头
     * @param   trustedProxyRules
     *          按行配置的可信代理 IP 或 CIDR 规则
     */
    public static void updateConfig(String headers, String trustedProxyRules) {
        clientIpConfig = new ClientIpConfig(
                List.copyOf(StringUtils.splitLines(headers)), List.copyOf(StringUtils.splitLines(trustedProxyRules)));
    }

    /**
     * 获取指定请求的客户端 IP.
     *
     * @param   request
     *          HTTP 请求
     * @return  客户端 IP；请求不存在或 TCP 对端地址无效时返回 null
     */
    public static String getClientIp(HttpServletRequest request) {
        return inspect(request).clientIp();
    }

    /**
     * 获取指定请求的客户端 IP，获取失败时抛出系统异常.
     *
     * @param   request
     *          HTTP 请求
     * @return  客户端 IP
     */
    public static String getRequiredClientIp(HttpServletRequest request) {
        return requireClientIp(getClientIp(request));
    }

    /**
     * 获取当前请求上下文中的客户端 IP.
     *
     * @return  客户端 IP；无请求上下文或 TCP 对端地址无效时返回 null
     */
    public static String getClientIp() {
        if (RequestContextHolder.getRequestAttributes() == null) {
            return null;
        }
        return getClientIp(RequestHolder.getRequest());
    }

    /**
     * 获取当前请求上下文中的客户端 IP，获取失败时抛出系统异常.
     *
     * @return  客户端 IP
     */
    public static String getRequiredClientIp() {
        return requireClientIp(getClientIp());
    }

    /**
     * 按当前运行时配置检查指定请求的客户端 IP 识别过程.
     *
     * @param   request
     *          HTTP 请求
     * @return  客户端 IP 识别详情
     */
    public static ClientIpInspection inspect(HttpServletRequest request) {
        ClientIpConfig config = clientIpConfig;
        return inspect(request,
                config.headers().toArray(String[]::new),
                config.trustedProxyRules().toArray(String[]::new));
    }

    /**
     * 按指定候选配置检查请求的客户端 IP 识别过程，不修改当前运行时配置.
     *
     * @param   request
     *          HTTP 请求
     * @param   headers
     *          按优先级排列的客户端真实 IP 请求头
     * @param   trustedProxyRules
     *          可信代理 IP 或 CIDR 规则
     * @return  客户端 IP 识别详情
     */
    public static ClientIpInspection inspect(HttpServletRequest request, String[] headers, String[] trustedProxyRules) {
        if (request == null) {
            return new ClientIpInspection(null, false, null, null, null, List.of());
        }

        String remoteAddress = normalizeIp(request.getRemoteAddr());
        boolean trustedProxy = remoteAddress != null && matchesAnyIpRule(remoteAddress, trustedProxyRules);
        List<ClientIpHeaderInspection> headerInspections = inspectHeaders(request, headers, trustedProxyRules);
        ClientIpHeaderInspection selectedHeader = headerInspections.stream()
                .filter(item -> item.clientIp() != null)
                .findFirst()
                .orElse(null);

        String forwardedAddress = selectedHeader == null ? null : selectedHeader.clientIp();
        String matchedHeader = selectedHeader == null ? null : selectedHeader.headerName();
        String clientIp = trustedProxy && forwardedAddress != null ? forwardedAddress : remoteAddress;
        List<ClientIpHeaderInspection> selectedInspections = headerInspections.stream()
                .map(item -> new ClientIpHeaderInspection(
                        item.headerName(), item.present(), item.clientIp(),
                        selectedHeader != null && item.headerName().equals(selectedHeader.headerName())))
                .toList();
        return new ClientIpInspection(
                remoteAddress, trustedProxy, forwardedAddress, matchedHeader, clientIp, selectedInspections);
    }

    /**
     * 同 {@link #inspect(HttpServletRequest, String[], String[])}，请求头和规则以换行分隔的文本传入.
     *
     * @param   request
     *          HTTP 请求
     * @param   headers
     *          按行配置的客户端真实 IP 请求头
     * @param   trustedProxyRules
     *          按行配置的可信代理 IP 或 CIDR 规则
     * @return  客户端 IP 识别详情
     */
    public static ClientIpInspection inspect(HttpServletRequest request, String headers, String trustedProxyRules) {
        return inspect(request, StringUtils.splitLines(headers).toArray(String[]::new),
                StringUtils.splitLines(trustedProxyRules).toArray(String[]::new));
    }

    /**
     * 判断文本是否为合法 IP 或 CIDR 规则.
     *
     * @param   rule
     *          IP 或 CIDR 规则
     * @return  是否合法
     */
    public static boolean isValidIpRule(String rule) {
        return parseIpRule(rule) != null;
    }

    /**
     * 当保存的配置恰为 CF-Connecting-IP、EO-Connecting-IP、True-Client-IP 三项历史默认头时，补全为包含 X-Forwarded-For 等的完整列表，保持识别结果不变.
     *
     * @param   configuredHeaders
     *          已保存的请求头配置
     * @return  完整显式请求头配置
     */
    public static String normalizeConfiguredHeaders(String configuredHeaders) {
        if (LEGACY_DEFAULT_HEADERS.equals(normalizeLines(configuredHeaders))) {
            return EXPLICIT_DEFAULT_HEADERS;
        }
        return normalizeLines(configuredHeaders);
    }

    /**
     * 判断 IP 是否命中指定 IP 或 CIDR 规则.
     *
     * @param   ip
     *          待检查 IP
     * @param   rule
     *          IP 或 CIDR 规则
     * @return  是否命中
     */
    public static boolean matchesIpRule(String ip, String rule) {
        byte[] address = parseIpBytes(ip);
        ParsedIpRule parsedRule = parseIpRule(rule);
        if (address == null || parsedRule == null || address.length != parsedRule.networkAddress().length) {
            return false;
        }
        return prefixMatches(address, parsedRule.networkAddress(), parsedRule.prefixLength());
    }

    private static String normalizeLines(String rawValue) {
        return String.join("\n", StringUtils.splitLines(rawValue));
    }

    private static String requireClientIp(String clientIp) {
        if (StringUtils.isBlank(clientIp)) {
            throw new SystemException("无法获取客户端 IP，请检查可信代理 CIDR 与客户端 IP 请求头配置");
        }
        return clientIp;
    }

    private static List<ClientIpHeaderInspection> inspectHeaders(
            HttpServletRequest request, String[] headers, String[] trustedProxyRules) {
        if (headers == null || headers.length == 0) {
            return List.of();
        }
        List<ClientIpHeaderInspection> inspections = new ArrayList<>(headers.length);
        for (String header : headers) {
            if (StringUtils.isBlank(header)) {
                continue;
            }
            String headerName = header.trim();
            String headerValue = request.getHeader(headerName);
            inspections.add(new ClientIpHeaderInspection(
                    headerName, headerValue != null, extractClientIp(headerValue, trustedProxyRules), false));
        }
        return List.copyOf(inspections);
    }

    private static boolean matchesAnyIpRule(String ip, String[] rules) {
        if (rules == null || rules.length == 0) {
            return false;
        }
        for (String rule : rules) {
            if (matchesIpRule(ip, rule)) {
                return true;
            }
        }
        return false;
    }

    private static String extractClientIp(String rawValue, String[] trustedProxyRules) {
        if (StringUtils.isBlank(rawValue)) {
            return null;
        }
        List<String> addresses = new ArrayList<>();
        for (String part : rawValue.split(",")) {
            String ip = normalizeIp(part);
            if (ip != null) {
                addresses.add(ip);
            }
        }
        for (int i = addresses.size() - 1; i >= 0; i--) {
            String address = addresses.get(i);
            if (!matchesAnyIpRule(address, trustedProxyRules)) {
                return address;
            }
        }
        return addresses.isEmpty() ? null : addresses.getFirst();
    }

    private static String normalizeIp(String value) {
        if (StringUtils.isBlank(value)) {
            return null;
        }
        String candidate = value.trim();
        if (candidate.startsWith("[") && candidate.endsWith("]")) {
            candidate = candidate.substring(1, candidate.length() - 1);
        }
        if (candidate.indexOf(':') < 0) {
            return normalizeIpv4(candidate);
        }
        if (!candidate.matches("[0-9A-Fa-f:.]+")) {
            return null;
        }
        try {
            InetAddress address = InetAddress.getByName(candidate);
            return address.getHostAddress();
        } catch (UnknownHostException e) {
            return null;
        }
    }

    private static String normalizeIpv4(String value) {
        String[] parts = value.split("\\.", -1);
        if (parts.length != 4) {
            return null;
        }
        int[] octets = new int[4];
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].isEmpty() || !parts[i].chars().allMatch(Character::isDigit)) {
                return null;
            }
            try {
                octets[i] = Integer.parseInt(parts[i]);
            } catch (NumberFormatException e) {
                return null;
            }
            if (octets[i] < 0 || octets[i] > 255) {
                return null;
            }
        }
        return octets[0] + "." + octets[1] + "." + octets[2] + "." + octets[3];
    }

    private static ParsedIpRule parseIpRule(String rule) {
        if (StringUtils.isBlank(rule)) {
            return null;
        }
        String[] parts = rule.trim().split("/", -1);
        if (parts.length > 2) {
            return null;
        }
        byte[] address = parseIpBytes(parts[0]);
        if (address == null) {
            return null;
        }
        int maxPrefixLength = address.length * 8;
        int prefixLength = maxPrefixLength;
        if (parts.length == 2) {
            try {
                prefixLength = Integer.parseInt(parts[1]);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        if (prefixLength < 0 || prefixLength > maxPrefixLength) {
            return null;
        }
        return new ParsedIpRule(address, prefixLength);
    }

    private static byte[] parseIpBytes(String value) {
        String normalized = normalizeIp(value);
        if (normalized == null) {
            return null;
        }
        try {
            return InetAddress.getByName(normalized).getAddress();
        } catch (UnknownHostException e) {
            return null;
        }
    }

    private static boolean prefixMatches(byte[] address, byte[] networkAddress, int prefixLength) {
        int fullBytes = prefixLength / 8;
        for (int i = 0; i < fullBytes; i++) {
            if (address[i] != networkAddress[i]) {
                return false;
            }
        }
        int remainingBits = prefixLength % 8;
        if (remainingBits == 0) {
            return true;
        }
        int mask = 0xFF << (8 - remainingBits);
        return (address[fullBytes] & mask) == (networkAddress[fullBytes] & mask);
    }

    /**
     * 客户端 IP 识别详情.
     *
     * @param   remoteAddress
     *          TCP 对端地址
     * @param   trustedProxy
     *          TCP 对端是否命中可信代理规则
     * @param   forwardedAddress
     *          按请求头优先级识别出的客户端地址
     * @param   matchedHeader
     *          命中的请求头名称
     * @param   clientIp
     *          最终生效的客户端 IP
     * @param   headers
     *          各配置请求头的识别详情
     */
    public record ClientIpInspection(
            String remoteAddress,
            boolean trustedProxy,
            String forwardedAddress,
            String matchedHeader,
            String clientIp,
            List<ClientIpHeaderInspection> headers
    ) {
    }

    /**
     * 单个客户端 IP 请求头识别详情.
     *
     * @param   headerName
     *          请求头名称
     * @param   present
     *          当前请求是否包含该请求头
     * @param   clientIp
     *          从请求头中按可信代理链解析出的客户端 IP
     * @param   selected
     *          是否为按配置顺序命中的请求头
     */
    public record ClientIpHeaderInspection(
            String headerName,
            boolean present,
            String clientIp,
            boolean selected
    ) {
    }

    private record ClientIpConfig(List<String> headers, List<String> trustedProxyRules) {
    }

    private record ParsedIpRule(byte[] networkAddress, int prefixLength) {
    }

}