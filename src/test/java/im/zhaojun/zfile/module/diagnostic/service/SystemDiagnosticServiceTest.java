package im.zhaojun.zfile.module.diagnostic.service;

import com.sun.net.httpserver.HttpServer;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.diagnostic.model.enums.DiagnosticItemState;
import im.zhaojun.zfile.module.diagnostic.model.enums.DiagnosticStatus;
import im.zhaojun.zfile.module.diagnostic.model.request.SystemDiagnosticRequest;
import im.zhaojun.zfile.module.diagnostic.model.result.DiagnosticItemResult;
import im.zhaojun.zfile.module.diagnostic.service.PreviewReverseAccessProbe.ReverseAccessOutcome;
import im.zhaojun.zfile.module.diagnostic.service.PreviewReverseAccessProbe.ReverseAccessResult;
import im.zhaojun.zfile.module.dns.enums.DnsModeEnum;
import im.zhaojun.zfile.module.dns.enums.DnsTestModeEnum;
import im.zhaojun.zfile.module.dns.request.DnsTestRequest;
import im.zhaojun.zfile.module.dns.result.DnsCheckResult;
import im.zhaojun.zfile.module.dns.service.DnsManagementService;
import im.zhaojun.zfile.module.mail.model.entity.MailConfig;
import im.zhaojun.zfile.module.mail.model.result.MailConfigResult;
import im.zhaojun.zfile.module.mail.service.MailConfigService;
import im.zhaojun.zfile.module.mail.service.MailDeliveryService;
import im.zhaojun.zfile.module.onlyoffice.model.result.OnlyOfficeConfigTestResult;
import im.zhaojun.zfile.module.onlyoffice.service.OnlyOfficeConfigTestService;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.model.enums.StorageTypeEnum;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.storage.service.base.AbstractBaseFileService;
import im.zhaojun.zfile.testutil.StorageSourceContextTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import javax.sql.DataSource;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("系统诊断服务测试")
class SystemDiagnosticServiceTest {

    @Mock
    private DataSource dataSource;

    @Mock
    private Connection connection;

    @Mock
    private Statement statement;

    @Mock
    private ResultSet resultSet;

    @Mock
    private SystemConfigService systemConfigService;

    @Mock
    private DnsManagementService dnsManagementService;

    @Mock
    private StorageSourceService storageSourceService;

    @Mock
    private MailConfigService mailConfigService;

    @Mock
    private MailDeliveryService mailDeliveryService;

    @Mock
    private OnlyOfficeConfigTestService onlyOfficeConfigTestService;

    @Mock
    private PreviewAddressAnalyzer previewAddressAnalyzer;

    @Mock
    private PreviewReverseAccessProbe previewReverseAccessProbe;

    @Mock
    private AbstractBaseFileService<?> fileService;

    private SystemDiagnosticService service;

    private SystemConfigDTO systemConfig;

    private HttpServer httpServer;

    @BeforeEach
    void setUp() {
        service = newService(previewAddressAnalyzer);
        systemConfig = new SystemConfigDTO();
    }

    @AfterEach
    void tearDown() {
        if (httpServer != null) {
            httpServer.stop(0);
        }
        StorageSourceContextTestSupport.clear();
    }

    private SystemDiagnosticService newService(PreviewAddressAnalyzer addressAnalyzer) {
        return new SystemDiagnosticService(dataSource, systemConfigService, dnsManagementService,
                storageSourceService, mailConfigService, mailDeliveryService, onlyOfficeConfigTestService,
                addressAnalyzer, previewReverseAccessProbe);
    }

    private DiagnosticPlan plan(List<StorageSource> sources) {
        when(systemConfigService.getSystemConfig()).thenReturn(systemConfig);
        when(storageSourceService.findAllOrderByOrderNum()).thenReturn(sources);
        return service.plan(null);
    }

    private DiagnosticItemResult run(String key) {
        DiagnosticPlan plan = plan(List.of());
        DiagnosticPlan.Probe probe = plan.probes().stream().filter(p -> p.key().equals(key)).findFirst().orElseThrow();
        return service.execute(probe);
    }

    @Test
    @DisplayName("计划包含固定探针并按存储源顺序追加存储项，地址去除首尾空白与末尾斜杠")
    void plan_listsProbesInOrderAndNormalizesAddresses() {
        when(systemConfigService.getSystemConfig()).thenReturn(systemConfig);
        when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn("  https://zfile.example.com//  ");
        StorageSource first = storage(7, "本地", true);
        StorageSource second = storage(3, "备份", false);
        when(storageSourceService.findAllOrderByOrderNum()).thenReturn(List.of(first, second));
        SystemDiagnosticRequest request = new SystemDiagnosticRequest();
        request.setBrowserOrigin(" http://admin.example.com/ ");

        DiagnosticPlan plan = service.plan(request);

        assertEquals("https://zfile.example.com", plan.effectiveBackendAddress());
        assertEquals("http://admin.example.com", plan.browserOrigin());
        assertEquals(List.of("database", "filesystem", "tus-storage", "dns", "mail", "onlyoffice", "kkfileview",
                        "onlyoffice-topology", "kkfileview-topology", "storage-7", "storage-3"),
                plan.probes().stream().map(DiagnosticPlan.Probe::key).toList());
        assertEquals("备份", plan.probes().get(10).name());
        assertThrowsOnMutation(plan);
    }

    private void assertThrowsOnMutation(DiagnosticPlan plan) {
        org.junit.jupiter.api.Assertions.assertThrows(UnsupportedOperationException.class,
                () -> plan.probes().add(plan.probes().get(0)));
    }

    @Test
    @DisplayName("请求为空时浏览器来源为空")
    void plan_nullRequestHasNoBrowserOrigin() {
        DiagnosticPlan plan = plan(List.of());

        assertNull(plan.browserOrigin());
    }

    @Test
    @DisplayName("探针抛出异常时记为失败并脱敏，不向上抛出")
    void execute_convertsThrownExceptionToSanitizedFailure() {
        DiagnosticPlan.Probe probe = new DiagnosticPlan.Probe("k", "分类", "名称", () -> {
            throw new IllegalStateException("boom", new RuntimeException("password=hunter2 failed"));
        });

        DiagnosticItemResult result = service.execute(probe);

        assertEquals(DiagnosticStatus.FAILED, result.getStatus());
        assertEquals(DiagnosticItemState.FINISHED, result.getState());
        assertEquals("分类", result.getCategory());
        assertEquals("检测失败: password=*** failed", result.getMessage());
        assertEquals(0, result.getCostMs());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            access_token=abc123 next|access_token=*** next
            refresh-token: "a b c" tail|refresh-token: "***" tail
            Authorization: 'Bearer x y' end|Authorization: '***' end
            failed GET https://h.example.com/p?sig=zzz&x=1 now|failed GET https://h.example.com/p?*** now
            plain message|plain message
            """)
    @DisplayName("失败原因中的凭据与查询串被脱敏")
    void execute_redactsSecrets(String raw, String expected) {
        DiagnosticPlan.Probe probe = new DiagnosticPlan.Probe("k", "c", "n", () -> {
            throw new IllegalStateException(raw);
        });

        assertEquals("检测失败: " + expected, service.execute(probe).getMessage());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            Authorization: Bearer abc123 rejected|Authorization: *** rejected
            authorization=Bearer abc123|authorization=***
            Authorization: Basic dXNlcjpwYXNz failed|Authorization: *** failed
            Authorization: "Bearer a.b.c" end|Authorization: "***" end
            HTTP 401 with header Authorization: Bearer eyJhbGciOi.eyJzdWIi.sig-_x|HTTP 401 with header Authorization: ***
            upstream said Bearer abc123 is invalid|upstream said Bearer *** is invalid
            {"access_token":"abc123","x":1}|{"access_token":"***","x":1}
            token: Bearer abc123, retry|token: ***, retry
            password: hunter2; user=bob|password: *** user=bob
            GET https://h.example.com/p?token=abc123&x=1 failed|GET https://h.example.com/p?*** failed
            Bearer token expired|Bearer token expired
            Basic authentication is required|Basic authentication is required
            connect timed out after 5000 ms|connect timed out after 5000 ms
            """)
    @DisplayName("失败原因中的认证头与令牌整体被脱敏，其他文字保持原样")
    void execute_redactsCredentialValues(String raw, String expected) {
        DiagnosticPlan.Probe probe = new DiagnosticPlan.Probe("k", "c", "n", () -> {
            throw new IllegalStateException(raw);
        });

        String message = service.execute(probe).getMessage();

        assertEquals("检测失败: " + expected, message);
        assertFalse(message.contains("abc123") || message.contains("hunter2") || message.contains("dXNlcjpwYXNz"));
    }

    @Test
    @DisplayName("数据库探测返回 1 时正常并带出类型与版本")
    void database_healthy() throws Exception {
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery("SELECT 1")).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true);
        when(resultSet.getInt(1)).thenReturn(1);
        DatabaseMetaData metaData = org.mockito.Mockito.mock(DatabaseMetaData.class);
        when(connection.getMetaData()).thenReturn(metaData);
        when(metaData.getDatabaseProductName()).thenReturn("SQLite");
        when(metaData.getDatabaseProductVersion()).thenReturn("3.45");

        DiagnosticItemResult result = run("database");

        assertEquals(DiagnosticStatus.HEALTHY, result.getStatus());
        assertEquals("SQLite", result.getDetails().get("类型"));
        assertEquals("3.45", result.getDetails().get("版本"));
        verify(connection).close();
    }

    @Test
    @DisplayName("探测查询无结果时判定失败")
    void database_emptyResultFails() throws Exception {
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery("SELECT 1")).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(false);

        DiagnosticItemResult result = run("database");

        assertEquals(DiagnosticStatus.FAILED, result.getStatus());
        assertTrue(result.getMessage().contains("探测查询返回异常"));
    }

    @Test
    @DisplayName("探测查询返回非 1 时判定失败")
    void database_unexpectedValueFails() throws Exception {
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery("SELECT 1")).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true);
        when(resultSet.getInt(1)).thenReturn(0);

        assertEquals(DiagnosticStatus.FAILED, run("database").getStatus());
    }

    @Test
    @DisplayName("获取连接失败时给出脱敏原因")
    void database_connectionFailure() throws Exception {
        when(dataSource.getConnection()).thenThrow(new SQLException("password=pw refused"));

        DiagnosticItemResult result = run("database");

        assertEquals(DiagnosticStatus.FAILED, result.getStatus());
        assertEquals("数据库访问失败: password=*** refused", result.getMessage());
    }

    @Test
    @DisplayName("临时目录可写时返回路径和可用空间，且不遗留探测文件")
    void temporaryDirectory_healthyOrLowSpace() throws IOException {
        java.nio.file.Path tmp = java.nio.file.Paths.get(System.getProperty("java.io.tmpdir"));
        long before;
        try (var stream = java.nio.file.Files.list(tmp)) {
            before = stream.filter(p -> p.getFileName().toString().startsWith("zfile-diagnostic-")).count();
        }

        DiagnosticItemResult result = run("filesystem");

        long usableMb = Long.parseLong(result.getDetails().get("可用空间").replace(" MB", ""));
        assertEquals(usableMb < 100 ? DiagnosticStatus.WARNING : DiagnosticStatus.HEALTHY, result.getStatus());
        assertEquals(tmp.toAbsolutePath().normalize().toString(), result.getDetails().get("路径"));
        long after;
        try (var stream = java.nio.file.Files.list(tmp)) {
            after = stream.filter(p -> p.getFileName().toString().startsWith("zfile-diagnostic-")).count();
        }
        assertEquals(before, after);
    }

    @Test
    @DisplayName("上传设置中的缓存路径可写时正常，并带出路径、来源和运行账户")
    void tusStorage_configuredWritablePath_healthy(@TempDir java.nio.file.Path tempDir) {
        java.nio.file.Path storagePath = tempDir.resolve("tus");
        systemConfig.setTusStoragePath(storagePath.toString());

        DiagnosticItemResult result = run("tus-storage");

        assertEquals(DiagnosticStatus.HEALTHY, result.getStatus());
        assertEquals(storagePath.toAbsolutePath().normalize().toString(), result.getDetails().get("路径"));
        assertEquals("上传设置", result.getDetails().get("来源"));
        assertEquals(System.getProperty("user.name"), result.getDetails().get("运行账户"));
    }

    @Test
    @DisplayName("上传缓存目录不可写时判定失败并说明原因")
    void tusStorage_blockedPath_failed(@TempDir java.nio.file.Path tempDir) throws IOException {
        java.nio.file.Path blockedPath = java.nio.file.Files.writeString(tempDir.resolve("tus"), "occupied");
        systemConfig.setTusStoragePath(blockedPath.toString());

        DiagnosticItemResult result = run("tus-storage");

        assertEquals(DiagnosticStatus.FAILED, result.getStatus());
        assertTrue(result.getMessage().contains(blockedPath.toString()), result.getMessage());
        assertFalse(result.getDetails().containsKey("可用空间"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "null", textBlock = """
            CUSTOM|8.8.8.8|BOTH|success|HEALTHY
            CUSTOM|8.8.8.8|BOTH|WARN|WARNING
            CUSTOM|8.8.8.8|BOTH|error|FAILED
            CUSTOM|8.8.8.8|BOTH|null|FAILED
            CUSTOM|   |SYSTEM|success|HEALTHY
            CUSTOM|null|SYSTEM|success|HEALTHY
            SYSTEM|8.8.8.8|SYSTEM|success|HEALTHY
            null|8.8.8.8|SYSTEM|warn|WARNING
            """)
    @DisplayName("DNS 测试模式取决于配置，状态字符串映射为诊断状态")
    void dns_modeAndStatusMapping(String configMode, String server, DnsTestModeEnum expectedMode,
                                  String dnsStatus, DiagnosticStatus expected) {
        systemConfig.setDnsMode(configMode == null ? null : DnsModeEnum.valueOf(configMode));
        systemConfig.setCustomDnsServer(server);
        DnsCheckResult checkResult = new DnsCheckResult();
        checkResult.setDomain("www.zfile.vip");
        checkResult.setStatus(dnsStatus);
        checkResult.setMessage("msg");
        checkResult.setCustomDnsServer(server);
        when(dnsManagementService.testDns(org.mockito.ArgumentMatchers.any())).thenReturn(checkResult);

        DiagnosticItemResult result = run("dns");

        ArgumentCaptor<DnsTestRequest> captor = ArgumentCaptor.forClass(DnsTestRequest.class);
        verify(dnsManagementService).testDns(captor.capture());
        assertEquals(expectedMode, captor.getValue().getMode());
        assertEquals("www.zfile.vip", captor.getValue().getDomain());
        assertEquals(expected, result.getStatus());
        assertEquals("msg", result.getMessage());
        assertEquals(expectedMode.getValue(), result.getDetails().get("DNS 模式"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(booleans = false)
    @DisplayName("邮件未配置（configured 为 false 或空）时跳过且不测试连接")
    void mail_skippedWhenNotConfigured(Boolean configured) {
        MailConfigResult configResult = new MailConfigResult();
        configResult.setConfigured(configured);
        when(mailConfigService.getConfigResult()).thenReturn(configResult);

        DiagnosticItemResult result = run("mail");

        assertEquals(DiagnosticStatus.SKIPPED, result.getStatus());
        verifyNoInteractions(mailDeliveryService);
    }

    @Test
    @DisplayName("邮件连接成功时返回服务器信息")
    void mail_healthy() {
        MailConfigResult configResult = new MailConfigResult();
        configResult.setConfigured(true);
        when(mailConfigService.getConfigResult()).thenReturn(configResult);
        MailConfig config = new MailConfig();
        config.setHost("smtp.example.com");
        config.setPort(465);
        when(mailConfigService.getConfig()).thenReturn(config);

        DiagnosticItemResult result = run("mail");

        assertEquals(DiagnosticStatus.HEALTHY, result.getStatus());
        assertEquals("smtp.example.com:465", result.getDetails().get("服务器"));
        verify(mailDeliveryService).testConnection(config);
    }

    @Test
    @DisplayName("邮件连接失败时取根因并脱敏")
    void mail_failure() {
        MailConfigResult configResult = new MailConfigResult();
        configResult.setConfigured(true);
        when(mailConfigService.getConfigResult()).thenReturn(configResult);
        MailConfig config = new MailConfig();
        config.setHost("smtp.example.com");
        config.setPort(25);
        when(mailConfigService.getConfig()).thenReturn(config);
        doThrow(new RuntimeException("wrapper", new RuntimeException("auth failed password=pw")))
                .when(mailDeliveryService).testConnection(config);

        DiagnosticItemResult result = run("mail");

        assertEquals(DiagnosticStatus.FAILED, result.getStatus());
        assertEquals("auth failed password=***", result.getMessage());
        assertEquals("smtp.example.com:25", result.getDetails().get("服务器"));
    }

    @Test
    @DisplayName("OnlyOffice 未配置时跳过")
    void onlyOffice_skippedWhenBlank() {
        systemConfig.setOnlyOfficeUrl(" ");

        assertEquals(DiagnosticStatus.SKIPPED, run("onlyoffice").getStatus());
        verifyNoInteractions(onlyOfficeConfigTestService);
    }

    @Test
    @DisplayName("OnlyOffice 测试成功时正常，地址去除查询串")
    void onlyOffice_success() {
        systemConfig.setOnlyOfficeUrl("https://oo.example.com/path?key=secret");
        systemConfig.setOnlyOfficeSecret("s");
        OnlyOfficeConfigTestResult testResult = OnlyOfficeConfigTestResult.withSecret(true, true, "8.1", "ok", 12);
        when(onlyOfficeConfigTestService.test("https://oo.example.com/path?key=secret", "s")).thenReturn(testResult);

        DiagnosticItemResult result = run("onlyoffice");

        assertEquals(DiagnosticStatus.HEALTHY, result.getStatus());
        assertEquals(12, result.getCostMs());
        assertEquals("https://oo.example.com/path", result.getDetails().get("服务地址"));
        assertEquals("8.1", result.getDetails().get("版本"));
        assertEquals("true", result.getDetails().get("JWT"));
    }

    @Test
    @DisplayName("OnlyOffice 地址不可达判定失败")
    void onlyOffice_unreachableFails() {
        systemConfig.setOnlyOfficeUrl("https://oo.example.com");
        when(onlyOfficeConfigTestService.test("https://oo.example.com", null))
                .thenReturn(OnlyOfficeConfigTestResult.unreachable("无法连接", 3));

        assertEquals(DiagnosticStatus.FAILED, run("onlyoffice").getStatus());
    }

    @Test
    @DisplayName("OnlyOffice 失败时把处理说明写入详情并去除查询串")
    void onlyOffice_suggestionInDetails() {
        systemConfig.setOnlyOfficeUrl("https://oo.example.com");
        when(onlyOfficeConfigTestService.test("https://oo.example.com", null))
                .thenReturn(OnlyOfficeConfigTestResult.unreachable("ZFile 服务器连不上该地址", 3)
                        .withSuggestion("原因：connect to https://oo.example.com/healthcheck?token=secret failed"));

        DiagnosticItemResult result = run("onlyoffice");

        String detail = result.getDetails().get("说明");
        assertTrue(detail.startsWith("原因："));
        assertFalse(detail.contains("token=secret"));
    }

    @Test
    @DisplayName("OnlyOffice 密钥无效判定失败")
    void onlyOffice_invalidSecretFails() {
        systemConfig.setOnlyOfficeUrl("https://oo.example.com");
        when(onlyOfficeConfigTestService.test("https://oo.example.com", null))
                .thenReturn(OnlyOfficeConfigTestResult.withSecret(true, false, null, "密钥错误", 3));

        assertEquals(DiagnosticStatus.FAILED, run("onlyoffice").getStatus());
    }

    @Test
    @DisplayName("OnlyOffice 可达但未成功且密钥未判错时为警告")
    void onlyOffice_reachableButNotSuccessfulWarns() {
        systemConfig.setOnlyOfficeUrl("https://oo.example.com");
        when(onlyOfficeConfigTestService.test("https://oo.example.com", null))
                .thenReturn(OnlyOfficeConfigTestResult.jwtDisabled(true, "8.0", "未启用 JWT", 3));

        DiagnosticItemResult result = run("onlyoffice");

        assertEquals(DiagnosticStatus.WARNING, result.getStatus());
        assertEquals("false", result.getDetails().get("JWT"));
    }

    @Test
    @DisplayName("kkFileView 未配置时跳过")
    void kkFileView_skippedWhenBlank() {
        systemConfig.setKkFileViewUrl("");

        DiagnosticItemResult result = run("kkfileview");

        assertEquals(DiagnosticStatus.SKIPPED, result.getStatus());
        assertEquals("kkFileView 服务未配置", result.getMessage());
    }

    @Test
    @DisplayName("kkFileView 地址不是有效 HTTP/HTTPS URL 时失败且不发起请求")
    void kkFileView_invalidUrlFails() {
        systemConfig.setKkFileViewUrl("ftp://host/x");

        DiagnosticItemResult result = run("kkfileview");

        assertEquals(DiagnosticStatus.FAILED, result.getStatus());
        assertEquals("服务地址不是有效的 HTTP/HTTPS URL", result.getMessage());
    }

    @ParameterizedTest
    @CsvSource({"204,HEALTHY", "404,WARNING", "500,WARNING"})
    @DisplayName("kkFileView 按 HTTP 响应判定可达或警告")
    void kkFileView_httpResponses(int httpStatus, DiagnosticStatus expected) throws IOException {
        httpServer = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        httpServer.createContext("/", exchange -> {
            exchange.sendResponseHeaders(httpStatus, -1);
            exchange.close();
        });
        httpServer.start();
        systemConfig.setKkFileViewUrl("http://127.0.0.1:" + httpServer.getAddress().getPort() + "/p?token=abc");

        DiagnosticItemResult result = run("kkfileview");

        assertEquals(expected, result.getStatus());
        assertEquals(String.valueOf(httpStatus), result.getDetails().get("HTTP 状态"));
        assertEquals("http://127.0.0.1:" + httpServer.getAddress().getPort() + "/p",
                result.getDetails().get("服务地址"));
    }

    @Test
    @DisplayName("kkFileView 连接被拒绝时失败")
    void kkFileView_connectionRefusedFails() throws IOException {
        int closedPort;
        try (java.net.ServerSocket socket = new java.net.ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            closedPort = socket.getLocalPort();
        }
        systemConfig.setKkFileViewUrl("http://127.0.0.1:" + closedPort);

        DiagnosticItemResult result = run("kkfileview");

        assertEquals(DiagnosticStatus.FAILED, result.getStatus());
        assertTrue(result.getMessage().startsWith("服务地址无法连接: "));
    }

    @Test
    @DisplayName("反向访问探针在服务地址未配置时跳过且不实测")
    void topology_skippedWhenServiceUrlBlank() {
        DiagnosticItemResult onlyOffice = run("onlyoffice-topology");

        assertEquals(DiagnosticStatus.SKIPPED, onlyOffice.getStatus());
        assertEquals("OnlyOffice 未配置", onlyOffice.getMessage());
        verifyNoInteractions(previewReverseAccessProbe, previewAddressAnalyzer);
    }

    @Test
    @DisplayName("反向访问地址无效时不实测并沿用静态结论")
    void topology_invalidAddressSkipsProbe() {
        systemConfig.setKkFileViewUrl("bad");
        PreviewAddressAnalyzer.AddressInfo invalid = new PreviewAddressAnalyzer.AddressInfo(
                false, null, null, false, PreviewAddressAnalyzer.AddressScope.UNKNOWN, "");
        PreviewAddressAnalyzer.PreviewAddressAssessment assessment =
                new PreviewAddressAnalyzer.PreviewAddressAssessment(DiagnosticStatus.FAILED, "地址无效",
                        invalid, invalid, invalid);
        when(previewAddressAnalyzer.assess("kkFileView", "bad", null, null, false)).thenReturn(assessment);
        when(previewAddressAnalyzer.resolveStatus(assessment, null, false)).thenReturn(DiagnosticStatus.FAILED);

        DiagnosticItemResult result = run("kkfileview-topology");

        assertEquals(DiagnosticStatus.FAILED, result.getStatus());
        assertEquals("地址无效", result.getMessage());
        assertEquals("未实测", result.getDetails().get("实测结果"));
        assertFalse(result.getDetails().containsKey("kkFileView 回连来源"));
        verifyNoInteractions(previewReverseAccessProbe);
    }

    @Test
    @DisplayName("kkFileView 反向访问实测携带配置的访问密钥")
    void kkFileViewTopology_passesConfiguredAccessKeyToProbe() {
        systemConfig.setKkFileViewUrl("http://kk.example:8012");
        systemConfig.setKkFileViewAccessKey("instance-key");
        PreviewAddressAnalyzer.AddressInfo valid = new PreviewAddressAnalyzer.AddressInfo(
                true, "http", "kk.example", false, PreviewAddressAnalyzer.AddressScope.UNKNOWN, "");
        PreviewAddressAnalyzer.PreviewAddressAssessment assessment =
                new PreviewAddressAnalyzer.PreviewAddressAssessment(DiagnosticStatus.HEALTHY, "地址可用",
                        valid, valid, valid);
        when(previewAddressAnalyzer.assess("kkFileView", "http://kk.example:8012", null, null, false))
                .thenReturn(assessment);

        run("kkfileview-topology");

        verify(previewReverseAccessProbe).probeKkFileView("http://kk.example:8012", "instance-key", null);
    }

    @Test
    @DisplayName("存储源未启用时跳过且不测试连接")
    void storage_disabledIsSkipped() {
        StorageSource source = storage(5, "禁用源", false);
        DiagnosticPlan plan = plan(List.of(source));

        DiagnosticItemResult result = service.execute(plan.probes().get(plan.probes().size() - 1));

        assertEquals(DiagnosticStatus.SKIPPED, result.getStatus());
        assertEquals("storage-5", result.getKey());
        assertEquals("本地存储", result.getDetails().get("类型"));
        assertEquals("k5", result.getDetails().get("标识"));
    }

    @Test
    @DisplayName("启用的存储源连接成功时正常")
    void storage_enabledHealthy() {
        StorageSource source = storage(5, "本地", true);
        StorageSourceContextTestSupport.register("k5", 5, fileService);
        DiagnosticPlan plan = plan(List.of(source));

        DiagnosticItemResult result = service.execute(plan.probes().get(plan.probes().size() - 1));

        assertEquals(DiagnosticStatus.HEALTHY, result.getStatus());
        verify(fileService).testConnection();
    }

    @Test
    @DisplayName("启用的存储源连接异常时失败并脱敏，未注册的存储源同样失败")
    void storage_failures() {
        StorageSource source = storage(5, "本地", true);
        StorageSource unregistered = storage(6, "未初始化", true);
        StorageSourceContextTestSupport.register("k5", 5, fileService);
        doThrow(new RuntimeException("secret=abc denied")).when(fileService).testConnection();
        DiagnosticPlan plan = plan(List.of(source, unregistered));
        int size = plan.probes().size();

        DiagnosticItemResult failed = service.execute(plan.probes().get(size - 2));
        DiagnosticItemResult missing = service.execute(plan.probes().get(size - 1));

        assertEquals(DiagnosticStatus.FAILED, failed.getStatus());
        assertEquals("secret=*** denied", failed.getMessage());
        assertEquals(DiagnosticStatus.FAILED, missing.getStatus());
        assertEquals("k6", missing.getDetails().get("标识"));
    }

    /**
     * 反向访问「实测结论 + 静态拓扑分析」的合并规则，使用真实的地址分析器；用字面 IP 构造地址，避免依赖 DNS 解析结果。
     */
    @Nested
    @DisplayName("预览服务反向访问结论合并")
    class PreviewTopologyMergeTest {

        private static final String PUBLIC_BACKEND = "http://203.0.113.10:8080";

        private static final String LOOPBACK_BACKEND = "http://127.0.0.1:8080";

        private static final String PUBLIC_SERVICE = "http://203.0.113.20:8080";

        private static final String LOOPBACK_SERVICE = "http://127.0.0.1:8081";

        private SystemDiagnosticService diagnosticService;

        @BeforeEach
        void setUpTopology() {
            diagnosticService = newService(new PreviewAddressAnalyzer());
            when(storageSourceService.findAllOrderByOrderNum()).thenReturn(List.of());
        }

        @Test
        @DisplayName("实测确认可反向访问时，覆盖静态分析对环回地址的失败判定")
        void confirmed_overridesStaticFailure() {
            givenAddresses(LOOPBACK_BACKEND);
            givenProbeOutcome(ReverseAccessOutcome.CONFIRMED, "已实测确认预览服务可反向访问 ZFile", "203.0.113.20");

            DiagnosticItemResult item = runTopologyProbe();

            assertEquals(DiagnosticStatus.HEALTHY, item.getStatus());
            assertTrue(item.getMessage().contains("已实测确认"));
            assertTrue(item.getMessage().contains("静态分析仍提示"), "静态分析的风险说明应保留");
            assertEquals("203.0.113.20", item.getDetails().get("OnlyOffice 回连来源"));
        }

        @Test
        @DisplayName("实测明确无法访问时判定为异常")
        void rejected_reportsFailure() {
            givenAddresses(PUBLIC_BACKEND);
            givenProbeOutcome(ReverseAccessOutcome.REJECTED, "OnlyOffice 明确报告无法下载 ZFile 上的文件(error -4)", null);

            DiagnosticItemResult item = runTopologyProbe();

            assertEquals(DiagnosticStatus.FAILED, item.getStatus());
            assertTrue(item.getMessage().contains("实测无法访问"));
        }

        @Test
        @DisplayName("未观察到回连时，把静态分析的正常结论降级为警告")
        void inconclusive_downgradesHealthyToWarning() {
            givenAddresses(PUBLIC_BACKEND);
            givenProbeOutcome(ReverseAccessOutcome.INCONCLUSIVE, "预览服务未在探测窗口内回连 ZFile", null);

            DiagnosticItemResult item = runTopologyProbe();

            assertEquals(DiagnosticStatus.WARNING, item.getStatus());
            assertTrue(item.getMessage().contains("未能实测确认"));
        }

        @Test
        @DisplayName("无法实测时沿用静态分析结论")
        void unavailable_keepsStaticAssessment() {
            givenAddresses(PUBLIC_BACKEND);
            givenProbeOutcome(ReverseAccessOutcome.UNAVAILABLE, "未能驱动预览服务发起回连，无法实测反向访问", null);

            DiagnosticItemResult item = runTopologyProbe();

            assertEquals(DiagnosticStatus.HEALTHY, item.getStatus());
            assertEquals("未能驱动预览服务发起回连，无法实测反向访问", item.getDetails().get("实测结果"));
        }

        @Test
        @DisplayName("ZFile 与 OnlyOffice 同机部署且实测通过时判定正常")
        void confirmed_onSameHostDeployment() {
            givenAddresses(LOOPBACK_BACKEND, LOOPBACK_SERVICE);
            givenProbeOutcome(ReverseAccessOutcome.CONFIRMED, "已实测确认预览服务可反向访问 ZFile", "127.0.0.1");

            DiagnosticItemResult item = runTopologyProbe();

            assertEquals(DiagnosticStatus.HEALTHY, item.getStatus());
            assertEquals("127.0.0.1", item.getDetails().get("OnlyOffice 回连来源"));
        }

        @Test
        @DisplayName("同机环回部署无法实测时给出警告而非异常")
        void unavailable_onSameHostDeploymentWarnsOnly() {
            givenAddresses(LOOPBACK_BACKEND, LOOPBACK_SERVICE);
            givenProbeOutcome(ReverseAccessOutcome.UNAVAILABLE, "未能驱动预览服务发起回连，无法实测反向访问", null);

            DiagnosticItemResult item = runTopologyProbe();

            assertEquals(DiagnosticStatus.WARNING, item.getStatus());
            assertTrue(item.getMessage().contains("同一主机"));
        }

        @Test
        @DisplayName("预览服务未配置时跳过且不发起实测")
        void notConfigured_skipsProbe() {
            SystemConfigDTO config = new SystemConfigDTO();
            when(systemConfigService.getSystemConfig()).thenReturn(config);
            when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn(PUBLIC_BACKEND);

            DiagnosticItemResult item = runTopologyProbe();

            assertEquals(DiagnosticStatus.SKIPPED, item.getStatus());
        }

        private void givenAddresses(String backendAddress) {
            givenAddresses(backendAddress, PUBLIC_SERVICE);
        }

        private void givenAddresses(String backendAddress, String serviceAddress) {
            SystemConfigDTO config = new SystemConfigDTO();
            config.setOnlyOfficeUrl(serviceAddress);
            when(systemConfigService.getSystemConfig()).thenReturn(config);
            when(systemConfigService.getAxiosFromDomainOrSetting()).thenReturn(backendAddress);
        }

        private void givenProbeOutcome(ReverseAccessOutcome outcome, String message, String sourceAddress) {
            when(previewReverseAccessProbe.probeOnlyOffice(anyString(), any(), anyString()))
                    .thenReturn(new ReverseAccessResult(outcome, message, sourceAddress, 12));
        }

        private DiagnosticItemResult runTopologyProbe() {
            DiagnosticPlan plan = diagnosticService.plan(null);
            DiagnosticPlan.Probe probe = plan.probes().stream()
                    .filter(item -> "onlyoffice-topology".equals(item.key()))
                    .findFirst()
                    .orElseThrow();
            return diagnosticService.execute(probe);
        }

    }

    private StorageSource storage(int id, String name, Boolean enable) {
        StorageSource source = new StorageSource();
        source.setId(id);
        source.setName(name);
        source.setKey("k" + id);
        source.setEnable(enable);
        source.setType(StorageTypeEnum.LOCAL);
        return source;
    }

}