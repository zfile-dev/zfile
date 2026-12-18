package im.zhaojun.zfile.core.cli;

import tools.jackson.databind.node.ObjectNode;
import im.zhaojun.zfile.core.util.json.JsonUtil;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Properties;
import java.util.function.Supplier;

/**
 * 本机管理员重置命令，不启动 Spring；读取入口文件并通过回环地址请求主进程完成重置。
 *
 * @author zhaojun
 */
public final class ResetAdminCli {

    private static final String DEFAULT_USERNAME = "admin";

    private static final int CONNECT_TIMEOUT_MS = 3000;

    private static final int READ_TIMEOUT_MS = 10000;

    private ResetAdminCli() {
    }

    /**
     * CLI 入口。由 {@code ZfileApplication.main} 在识别到 {@code reset-admin} 子命令时调用。
     *
     * @param   args
     *          完整命令行参数，{@code args[0]} 为 {@code reset-admin}
     */
    public static void run(String[] args) {
        System.exit(execute(args, System.in, System.out, System.err, ResetAdminEndpointPathResolver::resolveEndpointFile));
    }

    /**
     * 执行命令并返回进程退出码，输入输出和入口文件位置由调用方提供。
     */
    static int execute(String[] args, InputStream stdin, PrintStream out, PrintStream err,
                       Supplier<Path> endpointFileSupplier) {
        try {
            Options options = parseArgs(args, out);
            if (options.help) {
                return 0;
            }
            Endpoint endpoint = resolveEndpoint(options, endpointFileSupplier);

            String username = options.username != null ? options.username : DEFAULT_USERNAME;
            boolean generated = !options.passwordStdin;
            String password = generated ? generatePassword() : readPasswordFromStdin(stdin);

            LoopbackResponse response = postLoopback(endpoint.port(), buildJson(endpoint.token(), username, password));
            ObjectNode responseBody = parseResponse(response);
            String code = responseBody.path("code").stringValue(null);

            if ("0".equals(code)) {
                out.println("✓ 管理员登录信息已重置");
                out.println("    已开启全站密码登录，管理员登录方式已恢复为跟随系统。请登录后核对登录安全设置。");
                out.println("    用户名: " + username);
                if (generated) {
                    out.println("    新密码: " + password);
                    out.println("    (随机生成，请尽快登录并在个人设置中修改)");
                }
                out.println("    已关闭图形验证码 / Turnstile / 双因素，管理员旧登录会话已失效。");
                return 0;
            }

            String msg = responseBody.path("msg").stringValue(null);
            if (code == null || msg == null) {
                throw new IllegalStateException("主服务返回的 JSON 缺少 code 或 msg (HTTP " + response.statusCode() + ")");
            }
            err.println("✗ 重置失败: " + msg);
            return 1;
        } catch (EndpointAccessDeniedException e) {
            // 入口文件已存在只是无权读取，主服务通常在运行，不再提示启动服务。
            err.println("✗ 重置失败: " + e.getMessage());
            return 1;
        } catch (Exception e) {
            err.println("✗ 重置失败: " + e.getMessage());
            err.println("    本功能要求 ZFile 主服务正在运行；若服务未启动，请先启动服务后再试。");
            return 1;
        }
    }

    // ==================== 参数解析 ====================

    private static Options parseArgs(String[] args, PrintStream out) {
        Options options = new Options();
        // args[0] 为子命令 reset-admin，从下标 1 开始解析选项
        for (int i = 1; i < args.length; i++) {
            String arg = args[i];
            switch (arg) {
                case "-u", "--username" -> options.username = readValue(args, ++i, arg);
                case "-p", "--password" -> throw new IllegalArgumentException(
                        "为避免密码出现在命令行和进程列表中，已禁用 " + arg
                                + "，请使用 --password-stdin");
                case "--password-stdin" -> options.passwordStdin = true;
                case "--port" -> options.port = Integer.parseInt(readValue(args, ++i, arg));
                case "-h", "--help" -> {
                    printUsage(out);
                    options.help = true;
                    return options;
                }
                default -> throw new IllegalArgumentException("未知参数: " + arg);
            }
        }
        return options;
    }

    private static String readValue(String[] args, int index, String arg) {
        if (index >= args.length) {
            throw new IllegalArgumentException("参数 " + arg + " 缺少值");
        }
        return args[index];
    }

    private static void printUsage(PrintStream out) {
        out.println("""
                本操作会开启全站密码登录，并将管理员的登录方式恢复为跟随系统。
                用法: zfile reset-admin [选项]
                  -u, --username <名称>    新管理员用户名 (默认 admin)
                      --password-stdin   从标准输入读取新密码 (省略则生成随机强密码并打印)
                      --port <端口>         主服务端口 (默认从入口文件读取)
                  -h, --help               显示帮助""");
    }

    static String readPasswordFromStdin(InputStream inputStream) throws Exception {
        BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8));
        String password = reader.readLine();
        if (password == null || password.isEmpty()) {
            throw new IllegalArgumentException("标准输入中的密码不能为空");
        }
        if (password.length() > 4096) {
            throw new IllegalArgumentException("标准输入中的密码过长");
        }
        return password;
    }

    // ==================== 入口文件解析 ====================

    private static Endpoint resolveEndpoint(Options options, Supplier<Path> endpointFileSupplier) throws Exception {
        Path endpointFile = endpointFileSupplier.get();
        try {
            return readEndpoint(endpointFile, options.port);
        } catch (NoSuchFileException e) {
            throw new IllegalStateException("未找到入口文件 " + endpointFile
                    + "，请确认主服务已启动且入口文件所在目录可写。", e);
        } catch (AccessDeniedException e) {
            throw new EndpointAccessDeniedException("没有权限读取入口文件 " + endpointFile
                    + "，请使用运行主服务的账户或管理员身份执行（Windows 服务模式请使用管理员终端或管理器的重置管理员菜单）。", e);
        }
    }

    static Endpoint readEndpoint(Path endpointFile, int overriddenPort) throws Exception {
        Properties properties = new Properties();
        try (BufferedReader reader = Files.newBufferedReader(endpointFile, StandardCharsets.UTF_8)) {
            properties.load(reader);
        }

        String token = properties.getProperty("token");
        if (token != null) {
            token = token.trim();
        }
        int port = overriddenPort;
        String configuredPort = properties.getProperty("port");
        if (overriddenPort <= 0 && configuredPort != null) {
            port = Integer.parseInt(configuredPort.trim());
        }
        if (token == null || port <= 0) {
            throw new IllegalStateException("入口文件内容不完整: " + endpointFile);
        }
        return new Endpoint(token, port);
    }

    // ==================== 回环 HTTP ====================

    static LoopbackResponse postLoopback(int port, String jsonBody) throws Exception {
        byte[] body = jsonBody.getBytes(StandardCharsets.UTF_8);
        URI uri = URI.create("http://127.0.0.1:" + port + "/internal/reset-admin");
        HttpURLConnection connection = (HttpURLConnection) uri.toURL().openConnection(Proxy.NO_PROXY);
        try {
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setRequestMethod("POST");
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("Content-Type", "application/json;charset=UTF-8");
            connection.setRequestProperty("Accept", "application/json");
            connection.setFixedLengthStreamingMode(body.length);
            connection.setDoOutput(true);
            try (var outputStream = connection.getOutputStream()) {
                outputStream.write(body);
            }

            int statusCode = connection.getResponseCode();
            InputStream responseStream = statusCode >= HttpURLConnection.HTTP_BAD_REQUEST
                    ? connection.getErrorStream()
                    : connection.getInputStream();
            String responseBody = responseStream == null
                    ? ""
                    : readUtf8(responseStream);
            return new LoopbackResponse(statusCode, responseBody);
        } finally {
            connection.disconnect();
        }
    }

    private static String readUtf8(InputStream inputStream) throws Exception {
        try (inputStream) {
            return new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    static ObjectNode parseResponse(LoopbackResponse response) {
        if (response.body().isBlank()) {
            throw new IllegalStateException("主服务返回空响应 (HTTP " + response.statusCode() + ")");
        }
        try {
            return JsonUtil.parseObjectNode(response.body());
        } catch (RuntimeException e) {
            throw new IllegalStateException("主服务返回无效 JSON (HTTP " + response.statusCode() + ")", e);
        }
    }

    static String buildJson(String token, String username, String password) {
        ObjectNode body = JsonUtil.createObject();
        body.put("token", token);
        body.put("username", username);
        body.put("password", password);
        return JsonUtil.toJson(body);
    }

    // ==================== 随机密码 ====================

    private static String generatePassword() {
        // 排除易混淆字符（0/O、1/l/I），保证可读；各类至少一个，长度 16
        String upper = "ABCDEFGHJKLMNPQRSTUVWXYZ";
        String lower = "abcdefghijkmnpqrstuvwxyz";
        String digit = "23456789";
        String special = "!@#$%^&*-_=+";
        String all = upper + lower + digit + special;

        SecureRandom random = new SecureRandom();
        char[] pwd = new char[16];
        pwd[0] = upper.charAt(random.nextInt(upper.length()));
        pwd[1] = lower.charAt(random.nextInt(lower.length()));
        pwd[2] = digit.charAt(random.nextInt(digit.length()));
        pwd[3] = special.charAt(random.nextInt(special.length()));
        for (int i = 4; i < pwd.length; i++) {
            pwd[i] = all.charAt(random.nextInt(all.length()));
        }
        for (int i = pwd.length - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            char tmp = pwd[i];
            pwd[i] = pwd[j];
            pwd[j] = tmp;
        }
        return new String(pwd);
    }

    // ==================== 内部数据结构 ====================

    private static final class Options {

        private String username;

        private boolean passwordStdin;

        private boolean help;

        private int port = -1;

    }

    record Endpoint(String token, int port) {
    }

    private static final class EndpointAccessDeniedException extends IllegalStateException {

        private EndpointAccessDeniedException(String message, Throwable cause) {
            super(message, cause);
        }

    }

    record LoopbackResponse(int statusCode, String body) {
    }

}