package im.zhaojun.zfile.core.net.rest.support;

import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.net.Authenticator;
import java.net.InetAddress;
import java.net.PasswordAuthentication;
import java.net.URL;
import java.util.Deque;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * 按代理端点维护凭证，支持 JDK 内部线程的认证回调。按需安装为默认 Authenticator，未匹配时委托原实例；同一端点并发使用不同凭证时记录警告。
 */
@Slf4j
public final class ProxyAuthenticatorSupport extends Authenticator {

    private static final Object INSTALL_LOCK = new Object();

    /**
     * 基于代理终端地址的凭证栈，保证 JDK 内部线程也能取到凭证。
     */
    private static final Map<ProxyEndpointKey, Deque<ProxyConfig>> CREDENTIAL_STACKS =
            new ConcurrentHashMap<>();

    private final Authenticator delegate;

    private ProxyAuthenticatorSupport(Authenticator delegate) {
        this.delegate = delegate;
    }

    public static <T> T callWith(ProxyConfig proxyConfig, Callable<T> action) throws IOException {
        if (proxyConfig == null || !proxyConfig.hasCredential()) {
            return invoke(action, "执行 HTTP 请求失败");
        }

        ProxyEndpointKey endpointKey = ProxyEndpointKey.from(proxyConfig);
        if (endpointKey == null) {
            return invoke(action, "执行带代理认证的 HTTP 请求失败");
        }
        ensureInstalled();
        if (log.isDebugEnabled()) {
            log.debug("注册代理凭证, endpoint={} username={}", endpointKey, proxyConfig.getUsername());
        }
        registerCredential(endpointKey, proxyConfig);
        try {
            return invoke(action, "执行带代理认证的 HTTP 请求失败");
        } finally {
            if (log.isDebugEnabled()) {
                log.debug("注销代理凭证, endpoint={} username={}", endpointKey, proxyConfig.getUsername());
            }
            unregisterCredential(endpointKey, proxyConfig);
        }
    }

    private static <T> T invoke(Callable<T> action, String failureMessage) throws IOException {
        try {
            return action.call();
        } catch (IOException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IOException(failureMessage, ex);
        }
    }

    @Override
    protected PasswordAuthentication getPasswordAuthentication() {
        String requestingHost = getRequestingHost();
        int requestingPort = getRequestingPort();
        RequestorType requestorType = getRequestorType();
        String requestingProtocol = getRequestingProtocol();

        if (log.isDebugEnabled()) {
            log.debug("Authenticator 被调用: host={} port={} type={} protocol={}",
                    requestingHost, requestingPort, requestorType, requestingProtocol);
        }

        ProxyConfig proxyConfig = resolveCredential();
        if (proxyConfig == null) {
            if (log.isDebugEnabled()) {
                log.debug("未找到匹配的代理凭证, 转为委托默认 Authenticator, requestingHost={} requestingPort={}",
                        requestingHost, requestingPort);
            }
            return delegatePasswordAuthentication();
        }

        boolean isProxyRequest = requestorType == RequestorType.PROXY;
        boolean isSocksAuthRequest = requestorType == RequestorType.SERVER
                && isSocksProtocol(requestingProtocol);
        // Apache HttpClient 发起 SOCKS 认证时 RequestorType 会被标记为 SERVER，此处需要兼容
        if (!isProxyRequest && !isSocksAuthRequest) {
            if (log.isDebugEnabled()) {
                log.debug("非代理认证请求, 转为委托默认 Authenticator, type={} protocol={}",
                        requestorType, requestingProtocol);
            }
            return delegatePasswordAuthentication();
        }
        if (log.isDebugEnabled()) {
            log.debug("代理认证触发, host={} port={} type={} username={}",
                    proxyConfig.getHost(), proxyConfig.getPort(), requestorType, proxyConfig.getUsername());
        }
        return new PasswordAuthentication(proxyConfig.getUsername(), proxyConfig.getPassword().toCharArray());
    }

    private PasswordAuthentication delegatePasswordAuthentication() {
        if (delegate == null || delegate == this) {
            return null;
        }
        try {
            URL requestingUrl = getRequestingURL();
            return delegate.requestPasswordAuthenticationInstance(
                    getRequestingHost(),
                    getRequestingSite(),
                    getRequestingPort(),
                    getRequestingProtocol(),
                    getRequestingPrompt(),
                    getRequestingScheme(),
                    requestingUrl,
                    getRequestorType()
            );
        } catch (Exception ex) {
            log.warn("委托默认 Authenticator 执行失败", ex);
            return null;
        }
    }

    private static void ensureInstalled() {
        Authenticator current = Authenticator.getDefault();
        if (current instanceof ProxyAuthenticatorSupport) {
            return;
        }
        synchronized (INSTALL_LOCK) {
            current = Authenticator.getDefault();
            if (current instanceof ProxyAuthenticatorSupport) {
                return;
            }
            try {
                Authenticator.setDefault(new ProxyAuthenticatorSupport(current));
            } catch (SecurityException ex) {
                log.warn("设置默认 Authenticator 失败，将无法在 SOCKS 代理认证中自动获取凭证", ex);
            }
        }
    }

    private boolean isSocksProtocol(String protocol) {
        if (protocol == null) {
            return false;
        }
        return protocol.toUpperCase(Locale.ROOT).startsWith("SOCKS");
    }

    private ProxyConfig resolveCredential() {
        int requestingPort = getRequestingPort();
        String requestingHost = getRequestingHost();
        ProxyConfig proxyConfig = peekCredential(ProxyEndpointKey.from(requestingHost, requestingPort));
        if (proxyConfig != null) {
            return proxyConfig;
        }
        InetAddress requestingSite = getRequestingSite();
        if (requestingSite == null) {
            return null;
        }
        proxyConfig = peekCredential(ProxyEndpointKey.from(requestingSite.getHostAddress(), requestingPort));
        if (proxyConfig != null) {
            return proxyConfig;
        }
        return peekCredential(ProxyEndpointKey.from(requestingSite.getHostName(), requestingPort));
    }

    private static ProxyConfig peekCredential(ProxyEndpointKey key) {
        if (key == null) {
            return null;
        }
        Deque<ProxyConfig> stack = CREDENTIAL_STACKS.get(key);
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        return stack.peek();
    }

    private static void registerCredential(ProxyEndpointKey endpointKey, ProxyConfig proxyConfig) {
        Deque<ProxyConfig> stack = CREDENTIAL_STACKS.computeIfAbsent(endpointKey,
                key -> new ConcurrentLinkedDeque<>());
        ProxyConfig active = stack.peek();
        if (active != null && !isSameCredential(active, proxyConfig)) {
            log.warn("同一代理端点存在不同凭证的并发访问, endpoint={} 原用户={} 新用户={}",
                    endpointKey, active.getUsername(), proxyConfig.getUsername());
        }
        stack.push(proxyConfig);
    }

    private static void unregisterCredential(ProxyEndpointKey endpointKey, ProxyConfig proxyConfig) {
        Deque<ProxyConfig> stack = CREDENTIAL_STACKS.get(endpointKey);
        if (stack == null) {
            return;
        }
        boolean removed = stack.removeFirstOccurrence(proxyConfig);
        if (!removed) {
            log.warn("代理凭证上下文移除失败, endpoint={} proxyConfig={}", endpointKey, proxyConfig);
        }
        if (stack.isEmpty()) {
            CREDENTIAL_STACKS.remove(endpointKey, stack);
        }
    }

    private static boolean isSameCredential(ProxyConfig left, ProxyConfig right) {
        if (left == right) {
            return true;
        }
        if (left == null || right == null) {
            return false;
        }
        return Objects.equals(left.getUsername(), right.getUsername())
                && Objects.equals(left.getPassword(), right.getPassword());
    }

    /**
     * 代理端点标识，兼容主机名大小写。
     */
    private record ProxyEndpointKey(String host, int port) {

        private static ProxyEndpointKey from(ProxyConfig proxyConfig) {
            if (proxyConfig == null) {
                return null;
            }
            return from(proxyConfig.getHost(), proxyConfig.getPort());
        }

        private static ProxyEndpointKey from(String host, int port) {
            if (host == null || port <= 0) {
                return null;
            }
            return new ProxyEndpointKey(host.toLowerCase(Locale.ROOT), port);
        }

        @Override
        public String toString() {
            return host + ":" + port;
        }
    }

}