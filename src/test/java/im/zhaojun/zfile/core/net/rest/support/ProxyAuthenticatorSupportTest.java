package im.zhaojun.zfile.core.net.rest.support;

import im.zhaojun.zfile.core.net.rest.config.ProxyConfig;
import im.zhaojun.zfile.core.net.rest.enums.ProxyType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.Authenticator;
import java.net.Authenticator.RequestorType;
import java.net.InetAddress;
import java.net.PasswordAuthentication;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DisplayName("代理认证支持")
class ProxyAuthenticatorSupportTest {

    private Authenticator originalDefault;

    private final List<String> delegateRequests = new ArrayList<>();

    @BeforeEach
    void setUp() {
        originalDefault = Authenticator.getDefault();
        Authenticator.setDefault(new Authenticator() {
            @Override
            protected PasswordAuthentication getPasswordAuthentication() {
                delegateRequests.add(getRequestingHost() + ":" + getRequestingPort() + ":" + getRequestorType());
                return new PasswordAuthentication("delegate-user", "delegate-pass".toCharArray());
            }
        });
    }

    @AfterEach
    void tearDown() {
        Authenticator.setDefault(originalDefault);
    }

    @Test
    @DisplayName("代理请求匹配端点时返回该代理的凭证，主机名不区分大小写")
    void proxyRequest_matchingEndpoint_returnsConfiguredCredential() throws Exception {
        ProxyConfig config = config("Proxy.Test", 8080, "alice", "s3cret");

        PasswordAuthentication authentication = ProxyAuthenticatorSupport.callWith(config,
                () -> ask("proxy.test", null, 8080, "http", RequestorType.PROXY));

        assertEquals("alice", authentication.getUserName());
        assertEquals("s3cret", new String(authentication.getPassword()));
        assertEquals(List.of(), delegateRequests);
    }

    @Test
    @DisplayName("端口或主机不匹配时委托原默认 Authenticator")
    void proxyRequest_otherEndpoint_delegates() throws Exception {
        ProxyConfig config = config("proxy.test", 8080, "alice", "s3cret");

        PasswordAuthentication otherPort = ProxyAuthenticatorSupport.callWith(config,
                () -> ask("proxy.test", null, 9090, "http", RequestorType.PROXY));
        PasswordAuthentication otherHost = ProxyAuthenticatorSupport.callWith(config,
                () -> ask("other.test", null, 8080, "http", RequestorType.PROXY));

        assertEquals("delegate-user", otherPort.getUserName());
        assertEquals("delegate-user", otherHost.getUserName());
        assertEquals(List.of("proxy.test:9090:PROXY", "other.test:8080:PROXY"), delegateRequests);
    }

    @Test
    @DisplayName("原默认 Authenticator 不存在时未匹配请求返回 null")
    void unmatchedRequest_withoutOriginalAuthenticator_returnsNull() throws Exception {
        Authenticator.setDefault(null);
        ProxyConfig config = config("proxy.test", 8080, "alice", "s3cret");

        PasswordAuthentication authentication = ProxyAuthenticatorSupport.callWith(config,
                () -> ask("other.test", null, 8080, "http", RequestorType.PROXY));

        assertNull(authentication);
    }

    @Test
    @DisplayName("SERVER 类型请求仅在协议为 SOCKS 时使用代理凭证")
    void serverRequest_usesCredentialOnlyForSocksProtocol() throws Exception {
        ProxyConfig config = config("proxy.test", 1080, "bob", "pw");

        PasswordAuthentication socks = ProxyAuthenticatorSupport.callWith(config,
                () -> ask("proxy.test", null, 1080, "SOCKS5", RequestorType.SERVER));
        PasswordAuthentication http = ProxyAuthenticatorSupport.callWith(config,
                () -> ask("proxy.test", null, 1080, "http", RequestorType.SERVER));
        PasswordAuthentication noProtocol = ProxyAuthenticatorSupport.callWith(config,
                () -> ask("proxy.test", null, 1080, null, RequestorType.SERVER));

        assertEquals("bob", socks.getUserName());
        assertEquals("delegate-user", http.getUserName());
        assertEquals("delegate-user", noProtocol.getUserName());
    }

    @Test
    @DisplayName("请求未带主机名时按站点 IP 或站点主机名匹配端点")
    void request_withoutHost_matchesBySiteAddressOrName() throws Exception {
        InetAddress site = InetAddress.getByAddress("proxy.test", new byte[]{10, 0, 0, 1});
        ProxyConfig byIp = config("10.0.0.1", 3128, "ip-user", "pw");
        ProxyConfig byName = config("proxy.test", 3128, "name-user", "pw");

        PasswordAuthentication fromIp = ProxyAuthenticatorSupport.callWith(byIp,
                () -> ask(null, site, 3128, "http", RequestorType.PROXY));
        PasswordAuthentication fromName = ProxyAuthenticatorSupport.callWith(byName,
                () -> ask(null, site, 3128, "http", RequestorType.PROXY));
        PasswordAuthentication noSite = ProxyAuthenticatorSupport.callWith(byName,
                () -> ask(null, null, 3128, "http", RequestorType.PROXY));

        assertEquals("ip-user", fromIp.getUserName());
        assertEquals("name-user", fromName.getUserName());
        assertEquals("delegate-user", noSite.getUserName());
    }

    @Test
    @DisplayName("代理请求匹配的凭证在调用结束后移除")
    void credential_removedAfterCallEnds() throws Exception {
        ProxyConfig config = config("proxy.test", 8080, "alice", "s3cret");
        ProxyAuthenticatorSupport.callWith(config, () -> "done");

        PasswordAuthentication after = ask("proxy.test", null, 8080, "http", RequestorType.PROXY);

        assertEquals("delegate-user", after.getUserName());
    }

    @Test
    @DisplayName("动作抛出异常时同样移除凭证")
    void credential_removedWhenActionThrows() {
        ProxyConfig config = config("proxy.test", 8080, "alice", "s3cret");

        assertThrows(IOException.class, () -> ProxyAuthenticatorSupport.callWith(config, () -> {
            throw new IllegalStateException("boom");
        }));

        assertEquals("delegate-user", ask("proxy.test", null, 8080, "http", RequestorType.PROXY).getUserName());
    }

    @Test
    @DisplayName("同一端点嵌套注册时内层优先，内层结束后恢复外层凭证")
    void nestedCredentials_innermostWinsThenOuterRestored() throws Exception {
        ProxyConfig outer = config("proxy.test", 8080, "outer", "pw1");
        ProxyConfig inner = config("proxy.test", 8080, "inner", "pw2");

        List<String> seen = ProxyAuthenticatorSupport.callWith(outer, () -> {
            List<String> users = new ArrayList<>();
            users.add(ask("proxy.test", null, 8080, "http", RequestorType.PROXY).getUserName());
            users.add(ProxyAuthenticatorSupport.callWith(inner,
                    () -> ask("proxy.test", null, 8080, "http", RequestorType.PROXY).getUserName()));
            users.add(ask("proxy.test", null, 8080, "http", RequestorType.PROXY).getUserName());
            return users;
        });

        assertEquals(List.of("outer", "inner", "outer"), seen);
    }

    @Test
    @DisplayName("JDK 内部线程也能取得已注册的凭证")
    void credential_visibleFromOtherThread() throws Exception {
        ProxyConfig config = config("proxy.test", 8080, "alice", "s3cret");

        String user = ProxyAuthenticatorSupport.callWith(config, () -> {
            String[] holder = new String[1];
            Thread thread = new Thread(() ->
                    holder[0] = ask("proxy.test", null, 8080, "http", RequestorType.PROXY).getUserName());
            thread.start();
            thread.join();
            return holder[0];
        });

        assertEquals("alice", user);
    }

    @Test
    @DisplayName("首次注册时包装当前默认 Authenticator，重复注册不重复包装")
    void ensureInstalled_wrapsOnce() throws Exception {
        ProxyConfig config = config("proxy.test", 8080, "alice", "s3cret");

        ProxyAuthenticatorSupport.callWith(config, () -> "first");
        Authenticator installed = Authenticator.getDefault();
        ProxyAuthenticatorSupport.callWith(config, () -> "second");

        assertInstanceOf(ProxyAuthenticatorSupport.class, installed);
        assertSame(installed, Authenticator.getDefault());
    }

    @Test
    @DisplayName("没有代理配置或没有凭证时直接执行动作且不安装 Authenticator")
    void callWith_withoutCredential_runsActionDirectly() throws Exception {
        Authenticator before = Authenticator.getDefault();

        assertEquals("a", ProxyAuthenticatorSupport.callWith(null, () -> "a"));
        assertEquals("b", ProxyAuthenticatorSupport.callWith(config("proxy.test", 8080, "alice", " "), () -> "b"));
        assertEquals("c", ProxyAuthenticatorSupport.callWith(config("proxy.test", 8080, null, "pw"), () -> "c"));

        assertSame(before, Authenticator.getDefault());
    }

    @Test
    @DisplayName("端点无效时执行动作但不注册凭证")
    void callWith_invalidEndpoint_runsActionWithoutRegistering() throws Exception {
        ProxyConfig noPort = config("proxy.test", 0, "alice", "s3cret");
        ProxyConfig noHost = config(null, 8080, "alice", "s3cret");

        assertEquals("ok", ProxyAuthenticatorSupport.callWith(noPort, () -> "ok"));
        assertEquals("ok", ProxyAuthenticatorSupport.callWith(noHost, () -> "ok"));

        assertEquals("delegate-user", ask("proxy.test", null, 0, "http", RequestorType.PROXY).getUserName());
    }

    @Test
    @DisplayName("动作抛出受检异常以外的异常时包装为 IOException 并保留原因，IOException 原样抛出")
    void callWith_wrapsNonIoExceptionsOnly() {
        IllegalStateException cause = new IllegalStateException("boom");
        IOException io = new IOException("io");

        IOException noCredential = assertThrows(IOException.class, () -> ProxyAuthenticatorSupport.callWith(null, () -> {
            throw cause;
        }));
        IOException withCredential = assertThrows(IOException.class,
                () -> ProxyAuthenticatorSupport.callWith(config("proxy.test", 8080, "alice", "pw"), () -> {
                    throw cause;
                }));
        IOException invalidEndpoint = assertThrows(IOException.class,
                () -> ProxyAuthenticatorSupport.callWith(config("proxy.test", 0, "alice", "pw"), () -> {
                    throw cause;
                }));
        IOException rethrown = assertThrows(IOException.class, () -> ProxyAuthenticatorSupport.callWith(
                config("proxy.test", 8080, "alice", "pw"), () -> {
                    throw io;
                }));

        assertEquals("执行 HTTP 请求失败", noCredential.getMessage());
        assertEquals("执行带代理认证的 HTTP 请求失败", withCredential.getMessage());
        assertEquals("执行带代理认证的 HTTP 请求失败", invalidEndpoint.getMessage());
        assertSame(cause, noCredential.getCause());
        assertSame(cause, withCredential.getCause());
        assertSame(io, rethrown);
    }

    private PasswordAuthentication ask(String host, InetAddress site, int port, String protocol, RequestorType type) {
        return Authenticator.requestPasswordAuthentication(host, site, port, protocol, "prompt", "basic", null, type);
    }

    private ProxyConfig config(String host, int port, String username, String password) {
        return ProxyConfig.builder()
                .enabled(true)
                .type(ProxyType.HTTP)
                .host(host)
                .port(port)
                .username(username)
                .password(password)
                .build();
    }

}