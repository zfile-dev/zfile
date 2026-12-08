package im.zhaojun.zfile.core.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.xbill.DNS.AAAARecord;
import org.xbill.DNS.ARecord;
import org.xbill.DNS.DClass;
import org.xbill.DNS.Flags;
import org.xbill.DNS.Message;
import org.xbill.DNS.Record;
import org.xbill.DNS.Section;
import org.xbill.DNS.Type;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketException;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DisplayName("DNS 查询工具")
class DnsLookupUtilTest {

    @Test
    @DisplayName("主机省略端口时使用 53，带端口时使用指定端口，并忽略首尾空白")
    void parseDnsServerConfig_hostWithOptionalPort() {
        assertEquals(new DnsLookupUtil.DnsServerConfig("223.5.5.5", 53), DnsLookupUtil.parseDnsServerConfig("223.5.5.5"));
        assertEquals(new DnsLookupUtil.DnsServerConfig("223.5.5.5", 5353), DnsLookupUtil.parseDnsServerConfig(" 223.5.5.5:5353 "));
        assertEquals(new DnsLookupUtil.DnsServerConfig("dns.example.com", 65535), DnsLookupUtil.parseDnsServerConfig("dns.example.com:65535"));
    }

    @Test
    @DisplayName("IPv6 字面量带方括号时可指定端口，不带方括号时整体视为主机")
    void parseDnsServerConfig_ipv6() {
        assertEquals(new DnsLookupUtil.DnsServerConfig("2400:3200::1", 53), DnsLookupUtil.parseDnsServerConfig("[2400:3200::1]"));
        assertEquals(new DnsLookupUtil.DnsServerConfig("2400:3200::1", 5353), DnsLookupUtil.parseDnsServerConfig("[2400:3200::1]:5353"));
        assertEquals(new DnsLookupUtil.DnsServerConfig("2400:3200::1", 53), DnsLookupUtil.parseDnsServerConfig("2400:3200::1"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  ", "[::1", "[::1]x", "[::1]:", "[::1]:0", "[]", "1.1.1.1:", "1.1.1.1:0",
            "1.1.1.1:65536", "1.1.1.1:abc", "1.1.1.1:-1", "a b:53", "a b", ":53", " :53", ":", ":0", "[]:53",
            "1.1.1.1: 53", "1.1.1.1:5 3", "1.1.1.1:+", "1.1.1.1:99999999999", "[::1]:abc", "[::1] :53",
            "[ ]:53", "[::1]:65536"})
    @DisplayName("格式错误的 DNS 服务器抛出带原始输入的 IllegalArgumentException")
    void parseDnsServerConfig_invalid(String dnsServer) {
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> DnsLookupUtil.parseDnsServerConfig(dnsServer));

        assertEquals("DNS 服务器格式错误: " + dnsServer, exception.getMessage());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" "})
    @DisplayName("DNS 服务器为空时不解析")
    void resolveByDnsServer_blankServer_returnsNull(String dnsServer) {
        assertNull(DnsLookupUtil.resolveByDnsServer("example.test", dnsServer));
    }

    @Test
    @DisplayName("DNS 服务器格式错误时返回 null 而不是抛出异常")
    void resolveByDnsServer_invalidServer_returnsNull() {
        assertNull(DnsLookupUtil.resolveByDnsServer("example.test", "127.0.0.1:99999"));
    }

    @Test
    @DisplayName("向指定 DNS 服务器查询 A 与 AAAA 记录并合并结果，域名补全结尾点")
    void resolveByDnsServer_mergesAAndAaaaAnswers() throws Exception {
        try (FakeDnsServer server = new FakeDnsServer(InetAddress.getByName("10.1.2.3"), InetAddress.getByName("2001:db8::7"))) {
            String[] relative = DnsLookupUtil.resolveByDnsServer("example.test", "127.0.0.1:" + server.port());
            String[] absolute = DnsLookupUtil.resolveByDnsServer("example.test.", "127.0.0.1:" + server.port());

            assertArrayEquals(new String[]{"10.1.2.3", "2001:db8:0:0:0:0:0:7"}, relative);
            assertArrayEquals(relative, absolute);
            assertEquals(List.of("example.test.:A", "example.test.:AAAA", "example.test.:A", "example.test.:AAAA"), server.queries());
        }
    }

    @Test
    @DisplayName("只有一种记录时只返回该记录")
    void resolveByDnsServer_onlyIpv4Answer() throws Exception {
        try (FakeDnsServer server = new FakeDnsServer(InetAddress.getByName("10.9.8.7"), null)) {
            assertArrayEquals(new String[]{"10.9.8.7"},
                    DnsLookupUtil.resolveByDnsServer("example.test", "127.0.0.1:" + server.port()));
        }
    }

    @Test
    @DisplayName("服务器没有返回任何地址记录时返回 null")
    void resolveByDnsServer_noAnswer_returnsNull() throws Exception {
        try (FakeDnsServer server = new FakeDnsServer(null, null)) {
            assertNull(DnsLookupUtil.resolveByDnsServer("example.test", "127.0.0.1:" + server.port()));
        }
    }

    @Test
    @DisplayName("系统 DNS 列表中的每一项都是可被解析的 DNS 服务器配置")
    void getSystemDnsServers_entriesAreParseable() {
        List<String> servers = DnsLookupUtil.getSystemDnsServers();

        for (String server : servers) {
            assertFalse(server.isBlank());
            DnsLookupUtil.parseDnsServerConfig(server);
        }
    }

    /** 监听回环 UDP 端口的最小 DNS 服务器，按配置的 A/AAAA 地址应答并记录查询。 */
    private static final class FakeDnsServer implements AutoCloseable {

        private final DatagramSocket socket;

        private final Thread thread;

        private final List<String> queries = new CopyOnWriteArrayList<>();

        FakeDnsServer(InetAddress a, InetAddress aaaa) throws SocketException {
            socket = new DatagramSocket(0, InetAddress.getLoopbackAddress());
            thread = new Thread(() -> serve(a, aaaa), "fake-dns-server");
            thread.setDaemon(true);
            thread.start();
        }

        int port() {
            return socket.getLocalPort();
        }

        List<String> queries() {
            return queries;
        }

        private void serve(InetAddress a, InetAddress aaaa) {
            byte[] buffer = new byte[512];
            while (!socket.isClosed()) {
                try {
                    DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                    socket.receive(packet);
                    Message query = new Message(Arrays.copyOf(packet.getData(), packet.getLength()));
                    Record question = query.getQuestion();
                    queries.add(question.getName() + ":" + Type.string(question.getType()));
                    Message response = new Message(query.getHeader().getID());
                    response.getHeader().setFlag(Flags.QR);
                    response.getHeader().setFlag(Flags.AA);
                    response.addRecord(question, Section.QUESTION);
                    if (question.getType() == Type.A && a != null) {
                        response.addRecord(new ARecord(question.getName(), DClass.IN, 60, a), Section.ANSWER);
                    } else if (question.getType() == Type.AAAA && aaaa != null) {
                        response.addRecord(new AAAARecord(question.getName(), DClass.IN, 60, aaaa), Section.ANSWER);
                    }
                    byte[] wire = response.toWire();
                    socket.send(new DatagramPacket(wire, wire.length, packet.getSocketAddress()));
                } catch (Exception e) {
                    if (socket.isClosed()) {
                        return;
                    }
                }
            }
        }

        @Override
        public void close() {
            socket.close();
        }

    }

}