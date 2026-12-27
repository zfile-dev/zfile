package im.zhaojun.zfile.module.mcp;

import im.zhaojun.zfile.core.filter.CorsFilter;
import im.zhaojun.zfile.core.util.ClientIpUtils;
import im.zhaojun.zfile.core.util.RequestHolder;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;

@Component
@RequiredArgsConstructor
public class McpEndpointFilter extends OncePerRequestFilter {

    public static final String PATH = CorsFilter.MCP_ENDPOINT_PATH;

    private static final int MAX_BYTES = 2 * 1024 * 1024;

    private static final String METHODS = "POST, OPTIONS";

    private final SystemConfigService configs;

    private final McpKeyService keys;

    private final McpProtocolHandler protocol;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !CorsFilter.isMcpEndpointRequest(request);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws IOException {
        if (!Boolean.TRUE.equals(configs.getSystemConfig().getMcpEnabled())) {
            response.setStatus(404);
            return;
        }
        String origin = request.getHeader("Origin");
        response.addHeader("Vary", "Origin");
        if (origin != null) {
            if (Collections.list(request.getHeaders("Origin")).size() != 1 || !sameOrigin(origin, request)) {
                response.setStatus(403);
                return;
            }
            response.setHeader("Access-Control-Allow-Origin", origin);
        }
        if ("OPTIONS".equals(request.getMethod())) {
            response.setHeader("Allow", METHODS);
            response.setHeader("Access-Control-Allow-Methods", METHODS);
            response.setHeader("Access-Control-Allow-Headers", "Authorization, X-API-Key, MCP-Protocol-Version, Content-Type, Accept");
            response.setStatus(204);
            return;
        }
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", METHODS);
            response.setStatus(405);
            return;
        }
        McpPrincipal principal = keys.authenticate(credential(request));
        if (principal == null) {
            if (keys.allowFailure(ClientIpUtils.getRequiredClientIp(request))) {
                response.setHeader("WWW-Authenticate", "Bearer");
                response.setStatus(401);
            } else {
                response.setStatus(429);
            }
            return;
        }
        String version = request.getHeader("MCP-Protocol-Version");
        if (version != null && !McpProtocolHandler.VERSION.equals(version) && !McpProtocolHandler.PREVIOUS_VERSION.equals(version)) {
            response.setStatus(400);
            return;
        }
        if (request.getContentLengthLong() > MAX_BYTES) {
            response.setStatus(413);
            return;
        }
        byte[] body = request.getInputStream().readNBytes(MAX_BYTES + 1);
        if (body.length > MAX_BYTES) {
            response.setStatus(413);
            return;
        }
        var rpc = McpProtocolHandler.PREVIOUS_VERSION.equals(version)
                ? protocol.handle(body, principal, true) : protocol.handle(body, principal);
        if (rpc == null) {
            response.setStatus(202);
            return;
        }
        response.setContentType("application/json");
        response.getOutputStream().write(rpc.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static String credential(HttpServletRequest request) {
        if (request.getQueryString() != null) {
            return null;
        }
        var auth = Collections.list(request.getHeaders("Authorization"));
        var apiKey = Collections.list(request.getHeaders("X-API-Key"));
        if (auth.isEmpty() && apiKey.size() == 1) {
            return apiKey.getFirst();
        }
        if (auth.size() == 1 && apiKey.isEmpty() && auth.getFirst().regionMatches(true, 0, "Bearer ", 0, 7)) {
            return auth.getFirst().substring(7);
        }
        return null;
    }

    private static boolean sameOrigin(String origin, HttpServletRequest request) {
        try {
            URI uri = URI.create(origin);
            String scheme = uri.getScheme();
            if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
                return false;
            }
            if (uri.getHost() == null || uri.getRawUserInfo() != null || uri.getRawQuery() != null
                    || uri.getRawFragment() != null || !"".equals(uri.getRawPath())) {
                return false;
            }
            String address = RequestHolder.getRequestServerAddress(request);
            if (address != null && sameAuthority(uri, URI.create(address))) {
                return true;
            }
            var server = new URI(request.getScheme(), null, request.getServerName(), request.getServerPort(), null, null, null);
            return sameAuthority(uri, server);
        } catch (IllegalArgumentException | URISyntaxException e) {
            return false;
        }
    }

    private static boolean sameAuthority(URI origin, URI server) {
        return origin.getScheme().equalsIgnoreCase(server.getScheme()) && origin.getHost().equalsIgnoreCase(server.getHost())
                && effectivePort(origin) == effectivePort(server);
    }

    private static int effectivePort(URI uri) {
        return uri.getPort() >= 0 ? uri.getPort() : ("https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80);
    }

}