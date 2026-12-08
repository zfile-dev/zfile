package im.zhaojun.zfile.core.cli;

import tools.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpServer;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.util.function.Supplier;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/**
 * {@link ResetAdminCli} 测试。
 *
 * @author zhaojun
 */
@DisplayName("ResetAdminCli")
class ResetAdminCliTest {

    @TempDir
    private Path tempDir;

    @Test
    @DisplayName("从标准输入读取密码")
    void readPasswordFromStdin_validPassword_returnsPassword() throws Exception {
        ByteArrayInputStream input = new ByteArrayInputStream("SafePassword123!\n".getBytes(StandardCharsets.UTF_8));

        assertEquals("SafePassword123!", ResetAdminCli.readPasswordFromStdin(input));
    }

    @Test
    @DisplayName("标准输入密码为空时拒绝执行")
    void readPasswordFromStdin_emptyPassword_throwsException() {
        ByteArrayInputStream input = new ByteArrayInputStream("\n".getBytes(StandardCharsets.UTF_8));

        assertThrows(IllegalArgumentException.class, () -> ResetAdminCli.readPasswordFromStdin(input));
    }

    @Test
    @DisplayName("请求字段包含特殊字符时生成合法 JSON")
    void buildJson_specialCharacters_returnsValidJson() {
        String token = "token\"\\\b\f\u0000";
        String username = "admin\n\r\t";
        String password = "password\u001f";

        ObjectNode body = JsonUtil.parseObjectNode(ResetAdminCli.buildJson(token, username, password));

        assertEquals(token, body.get("token").textValue());
        assertEquals(username, body.get("username").textValue());
        assertEquals(password, body.get("password").textValue());
    }

    @Test
    @DisplayName("使用 Properties 读取入口文件")
    void readEndpoint_propertiesFile_returnsEndpoint() throws Exception {
        Path endpointFile = tempDir.resolve(".reset-admin-endpoint");
        Files.writeString(endpointFile, "port = 8080\ntoken = abc123\n", StandardCharsets.UTF_8);

        ResetAdminCli.Endpoint endpoint = ResetAdminCli.readEndpoint(endpointFile, -1);

        assertEquals("abc123", endpoint.token());
        assertEquals(8080, endpoint.port());
    }

    @Test
    @DisplayName("回环 HTTP 请求发送 JSON 并读取错误响应")
    void postLoopback_jsonRequest_readsErrorResponse() throws Exception {
        AtomicReference<String> requestMethod = new AtomicReference<>();
        AtomicReference<String> contentType = new AtomicReference<>();
        AtomicReference<String> requestBody = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/reset-admin", exchange -> {
            requestMethod.set(exchange.getRequestMethod());
            contentType.set(exchange.getRequestHeaders().getFirst("Content-Type"));
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            sendResponse(exchange, 400, "{\"code\":\"A0001\",\"msg\":\"密码\\n错误\"}");
        });
        server.start();

        try {
            String body = ResetAdminCli.buildJson("token", "admin", "password");

            ResetAdminCli.LoopbackResponse response = ResetAdminCli.postLoopback(server.getAddress().getPort(), body);

            assertEquals(400, response.statusCode());
            assertEquals("POST", requestMethod.get());
            assertEquals("application/json;charset=UTF-8", contentType.get());
            assertEquals(body, requestBody.get());
            assertEquals("密码\n错误", ResetAdminCli.parseResponse(response).get("msg").textValue());
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("标准输入只取第一行，4096 个字符可接受，超过则拒绝")
    void readPasswordFromStdin_firstLineAndLengthLimit() throws Exception {
        String max = "p".repeat(4096);

        assertEquals("first", ResetAdminCli.readPasswordFromStdin(stream("first\nsecond\n")));
        assertEquals(max, ResetAdminCli.readPasswordFromStdin(stream(max + "\n")));
        assertThrows(IllegalArgumentException.class, () -> ResetAdminCli.readPasswordFromStdin(stream(max + "x\n")));
        assertThrows(IllegalArgumentException.class, () -> ResetAdminCli.readPasswordFromStdin(stream("")));
    }

    @Test
    @DisplayName("入口文件的 token 和端口去除首尾空白")
    void readEndpoint_trimsValues() throws Exception {
        Path endpointFile = tempDir.resolve("trimmed");
        Files.writeString(endpointFile, "port=  9090  \ntoken=  abc  \n", StandardCharsets.UTF_8);

        ResetAdminCli.Endpoint endpoint = ResetAdminCli.readEndpoint(endpointFile, -1);

        assertEquals(new ResetAdminCli.Endpoint("abc", 9090), endpoint);
    }

    @Test
    @DisplayName("命令行指定端口时覆盖入口文件端口，且入口文件可不含端口")
    void readEndpoint_overriddenPortWins() throws Exception {
        Path withPort = tempDir.resolve("with-port");
        Files.writeString(withPort, "port=8080\ntoken=t\n", StandardCharsets.UTF_8);
        Path withoutPort = tempDir.resolve("without-port");
        Files.writeString(withoutPort, "token=t\n", StandardCharsets.UTF_8);

        assertEquals(7000, ResetAdminCli.readEndpoint(withPort, 7000).port());
        assertEquals(7000, ResetAdminCli.readEndpoint(withoutPort, 7000).port());
    }

    @Test
    @DisplayName("入口文件缺少 token、缺少端口或端口非法时报错")
    void readEndpoint_incompleteOrInvalidFile_throws() throws Exception {
        Path noToken = tempDir.resolve("no-token");
        Files.writeString(noToken, "port=8080\n", StandardCharsets.UTF_8);
        Path noPort = tempDir.resolve("no-port");
        Files.writeString(noPort, "token=t\n", StandardCharsets.UTF_8);
        Path badPort = tempDir.resolve("bad-port");
        Files.writeString(badPort, "port=abc\ntoken=t\n", StandardCharsets.UTF_8);
        Path zeroPort = tempDir.resolve("zero-port");
        Files.writeString(zeroPort, "port=0\ntoken=t\n", StandardCharsets.UTF_8);

        IllegalStateException incomplete = assertThrows(IllegalStateException.class, () -> ResetAdminCli.readEndpoint(noToken, -1));
        assertEquals("入口文件内容不完整: " + noToken, incomplete.getMessage());
        assertThrows(IllegalStateException.class, () -> ResetAdminCli.readEndpoint(noPort, -1));
        assertThrows(IllegalStateException.class, () -> ResetAdminCli.readEndpoint(zeroPort, -1));
        assertThrows(NumberFormatException.class, () -> ResetAdminCli.readEndpoint(badPort, -1));
    }

    @Test
    @DisplayName("入口文件不存在时读取失败")
    void readEndpoint_missingFile_throws() {
        assertThrows(IOException.class, () -> ResetAdminCli.readEndpoint(tempDir.resolve("absent"), -1));
    }

    @Test
    @DisplayName("响应体为空白或不是 JSON 对象时给出带 HTTP 状态码的错误")
    void parseResponse_blankOrInvalid_throwsWithStatus() {
        IllegalStateException blank = assertThrows(IllegalStateException.class,
                () -> ResetAdminCli.parseResponse(new ResetAdminCli.LoopbackResponse(502, "  ")));
        IllegalStateException invalid = assertThrows(IllegalStateException.class,
                () -> ResetAdminCli.parseResponse(new ResetAdminCli.LoopbackResponse(200, "<html>")));

        assertEquals("主服务返回空响应 (HTTP 502)", blank.getMessage());
        assertEquals("主服务返回无效 JSON (HTTP 200)", invalid.getMessage());
    }

    @Test
    @DisplayName("响应体为 JSON 对象时解析出 code 和 msg")
    void parseResponse_validObject_returnsFields() {
        ObjectNode body = ResetAdminCli.parseResponse(new ResetAdminCli.LoopbackResponse(200, "{\"code\":\"0\",\"msg\":\"ok\"}"));

        assertEquals("0", body.get("code").textValue());
        assertEquals("ok", body.get("msg").textValue());
    }

    @Test
    @DisplayName("回环请求读取 200 响应体，错误状态无响应体时返回空字符串")
    void postLoopback_successAndEmptyErrorBody() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/reset-admin", exchange -> {
            String requestBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (requestBody.contains("\"fail\"")) {
                exchange.sendResponseHeaders(500, -1);
                exchange.close();
                return;
            }
            sendResponse(exchange, 200, "{\"code\":\"0\",\"msg\":\"成功\"}");
        });
        server.start();

        try {
            int port = server.getAddress().getPort();

            ResetAdminCli.LoopbackResponse ok = ResetAdminCli.postLoopback(port, ResetAdminCli.buildJson("t", "admin", "pw"));
            ResetAdminCli.LoopbackResponse failed = ResetAdminCli.postLoopback(port, ResetAdminCli.buildJson("t", "fail", "pw"));

            assertEquals(200, ok.statusCode());
            assertEquals("成功", ResetAdminCli.parseResponse(ok).get("msg").textValue());
            assertEquals(500, failed.statusCode());
            assertEquals("", failed.body());
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("帮助选项打印用法并以 0 退出，不再解析后续参数")
    void execute_help_printsUsageAndReturnsZero() {
        Result result = execute(stream(""), "reset-admin", "-h", "--bogus");

        assertEquals(0, result.code());
        assertTrue(result.out().contains("用法: zfile reset-admin"));
        assertEquals("", result.err());
    }

    @ParameterizedTest
    @CsvSource({
            "--bogus,未知参数: --bogus",
            "-p,为避免密码出现在命令行和进程列表中，已禁用 -p，请使用 --password-stdin",
            "--password,为避免密码出现在命令行和进程列表中，已禁用 --password，请使用 --password-stdin",
            "-u,参数 -u 缺少值",
            "--port,参数 --port 缺少值"
    })
    @DisplayName("非法命令行参数以 1 退出并提示原因")
    void execute_invalidArgs_returnsOneWithMessage(String arg, String message) {
        Result result = execute(stream(""), "reset-admin", arg);

        assertEquals(1, result.code());
        assertTrue(result.err().startsWith("✗ 重置失败: " + message + "\n"), result.err());
        assertTrue(result.err().contains("请先启动服务后再试"));
        assertEquals("", result.out());
    }

    @Test
    @DisplayName("端口参数不是数字时以 1 退出")
    void execute_nonNumericPort_returnsOne() {
        Result result = execute(stream(""), "reset-admin", "--port", "abc");

        assertEquals(1, result.code());
        assertTrue(result.err().contains("✗ 重置失败: "));
    }

    @Test
    @DisplayName("入口文件不存在时提示路径并以 1 退出")
    void execute_missingEndpointFile_returnsOne() {
        Path missing = tempDir.resolve("absent");

        Result result = execute(stream(""), () -> missing, "reset-admin");

        assertEquals(1, result.code());
        assertTrue(result.err().contains("未找到入口文件 " + missing));
    }

    @Test
    @DisplayName("入口文件无权读取时提示权限而不是提示启动服务")
    void execute_unreadableEndpointFile_reportsAccessDenied() throws Exception {
        Path endpointFile = writeEndpoint("1");
        Files.setPosixFilePermissions(endpointFile, PosixFilePermissions.fromString("---------"));
        assumeFalse(Files.isReadable(endpointFile), "当前账户可绕过文件权限");

        Result result = execute(stream(""), () -> endpointFile, "reset-admin");

        assertEquals(1, result.code());
        assertTrue(result.err().startsWith("✗ 重置失败: 没有权限读取入口文件 " + endpointFile), result.err());
        assertFalse(result.err().contains("请先启动服务"), result.err());
    }

    @Test
    @DisplayName("无法确定入口文件位置时以 1 退出")
    void execute_endpointResolutionFails_returnsOne() {
        Result result = execute(stream(""), () -> {
            throw new IllegalStateException("无法确定程序目录");
        }, "reset-admin");

        assertEquals(1, result.code());
        assertTrue(result.err().startsWith("✗ 重置失败: 无法确定程序目录"));
    }

    @Test
    @DisplayName("标准输入密码为空时不请求主服务并以 1 退出")
    void execute_emptyStdinPassword_returnsOneWithoutRequest() throws Exception {
        Path endpointFile = writeEndpoint("1");

        Result result = execute(stream("\n"), () -> endpointFile, "reset-admin", "--password-stdin");

        assertEquals(1, result.code());
        assertTrue(result.err().contains("标准输入中的密码不能为空"));
    }

    @Test
    @DisplayName("主服务不可达时以 1 退出并提示先启动服务")
    void execute_serverUnreachable_returnsOne() throws Exception {
        int freePort;
        try (java.net.ServerSocket socket = new java.net.ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress())) {
            freePort = socket.getLocalPort();
        }
        Path endpointFile = writeEndpoint(String.valueOf(freePort));

        Result result = execute(stream(""), () -> endpointFile, "reset-admin");

        assertEquals(1, result.code());
        assertTrue(result.err().contains("请先启动服务后再试"));
    }

    @Test
    @DisplayName("随机密码重置成功时打印用户名和新密码，请求体携带入口 token")
    void execute_generatedPassword_printsCredentialsAndSendsRequest() throws Exception {
        AtomicReference<String> requestBody = new AtomicReference<>();
        HttpServer server = startServer(200, "{\"code\":\"0\",\"msg\":\"ok\"}", requestBody);

        try {
            Path endpointFile = writeEndpoint(String.valueOf(server.getAddress().getPort()));

            Result result = execute(stream(""), () -> endpointFile, "reset-admin");

            assertEquals(0, result.code());
            ObjectNode sent = JsonUtil.parseObjectNode(requestBody.get());
            assertEquals("tok", sent.get("token").textValue());
            assertEquals("admin", sent.get("username").textValue());
            String password = sent.get("password").textValue();
            assertEquals(16, password.length());
            assertTrue(result.out().contains("用户名: admin"));
            assertTrue(result.out().contains("新密码: " + password));
            assertTrue(result.out().contains("随机生成"));
            assertEquals("", result.err());
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("标准输入密码重置成功时发送该密码且不打印")
    void execute_stdinPassword_sendsPasswordWithoutPrintingIt() throws Exception {
        AtomicReference<String> requestBody = new AtomicReference<>();
        HttpServer server = startServer(200, "{\"code\":\"0\",\"msg\":\"ok\"}", requestBody);

        try {
            Path endpointFile = writeEndpoint("1");

            Result result = execute(stream("Secret-Pass1\n"), () -> endpointFile, "reset-admin",
                    "--password-stdin", "-u", "root", "--port", String.valueOf(server.getAddress().getPort()));

            assertEquals(0, result.code());
            ObjectNode sent = JsonUtil.parseObjectNode(requestBody.get());
            assertEquals("root", sent.get("username").textValue());
            assertEquals("Secret-Pass1", sent.get("password").textValue());
            assertTrue(result.out().contains("用户名: root"));
            assertFalse(result.out().contains("Secret-Pass1"));
            assertFalse(result.out().contains("新密码"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("主服务返回非 0 业务码时输出 msg 并以 1 退出")
    void execute_businessFailure_printsMessageAndReturnsOne() throws Exception {
        HttpServer server = startServer(400, "{\"code\":\"A0001\",\"msg\":\"令牌无效\"}", new AtomicReference<>());

        try {
            Path endpointFile = writeEndpoint(String.valueOf(server.getAddress().getPort()));

            Result result = execute(stream(""), () -> endpointFile, "reset-admin");

            assertEquals(1, result.code());
            assertEquals("✗ 重置失败: 令牌无效\n", result.err());
            assertEquals("", result.out());
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("主服务响应缺少 code 或 msg 时带 HTTP 状态码报错")
    void execute_responseMissingFields_returnsOne() throws Exception {
        HttpServer server = startServer(200, "{\"code\":\"A0001\"}", new AtomicReference<>());

        try {
            Path endpointFile = writeEndpoint(String.valueOf(server.getAddress().getPort()));

            Result result = execute(stream(""), () -> endpointFile, "reset-admin");

            assertEquals(1, result.code());
            assertTrue(result.err().contains("主服务返回的 JSON 缺少 code 或 msg (HTTP 200)"));
        } finally {
            server.stop(0);
        }
    }

    private Path writeEndpoint(String port) throws IOException {
        Path endpointFile = tempDir.resolve("endpoint-" + System.nanoTime());
        Files.writeString(endpointFile, "port=" + port + "\ntoken=tok\n", StandardCharsets.UTF_8);
        return endpointFile;
    }

    private static HttpServer startServer(int status, String response, AtomicReference<String> requestBody) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/reset-admin", exchange -> {
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            sendResponse(exchange, status, response);
        });
        server.start();
        return server;
    }

    private static Result execute(InputStream stdin, String... args) {
        return execute(stdin, () -> {
            throw new AssertionError("参数解析阶段失败时不应解析入口文件");
        }, args);
    }

    private static Result execute(InputStream stdin, Supplier<Path> endpointFile, String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int code = ResetAdminCli.execute(args, stdin, new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8), endpointFile);
        return new Result(code, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
    }

    private record Result(int code, String out, String err) {
    }

    private static ByteArrayInputStream stream(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }

    private static void sendResponse(com.sun.net.httpserver.HttpExchange exchange, int statusCode, String response)
            throws IOException {
        byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json;charset=UTF-8");
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (var outputStream = exchange.getResponseBody()) {
            outputStream.write(bytes);
        }
    }

}