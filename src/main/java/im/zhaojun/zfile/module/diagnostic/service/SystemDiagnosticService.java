package im.zhaojun.zfile.module.diagnostic.service;

import im.zhaojun.zfile.core.net.rest.manager.RestClientHandle;
import im.zhaojun.zfile.core.net.rest.support.RestClientSupport;
import im.zhaojun.zfile.core.util.ExceptionMessageUtils;
import im.zhaojun.zfile.core.util.LogSanitizer;
import im.zhaojun.zfile.core.util.StringUtils;
import im.zhaojun.zfile.core.util.UrlUtils;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.diagnostic.model.enums.DiagnosticStatus;
import im.zhaojun.zfile.module.diagnostic.model.request.SystemDiagnosticRequest;
import im.zhaojun.zfile.module.diagnostic.model.result.DiagnosticItemResult;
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
import im.zhaojun.zfile.module.storage.context.StorageSourceContext;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.model.result.TusStorageStatusResult;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.storage.tus.TusStorageInspector;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

import javax.sql.DataSource;
import java.net.URI;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * 编排系统诊断探针并执行单项检查，调度和进度由 {@link SystemDiagnosticTaskService} 负责。
 * 探针在事务外执行，单项异常转换为脱敏结果。
 *
 * @author zhaojun
 */
@Slf4j
@Service
public class SystemDiagnosticService {

    private static final String CATEGORY_CORE = "基础环境";

    private static final String CATEGORY_NETWORK = "网络与 DNS";

    private static final String CATEGORY_STORAGE = "存储源";

    private static final String CATEGORY_PREVIEW = "在线预览";

    private static final String CATEGORY_MAIL = "邮件服务";

    private final DataSource dataSource;

    private final SystemConfigService systemConfigService;

    private final DnsManagementService dnsManagementService;

    private final StorageSourceService storageSourceService;

    private final MailConfigService mailConfigService;

    private final MailDeliveryService mailDeliveryService;

    private final OnlyOfficeConfigTestService onlyOfficeConfigTestService;

    private final PreviewAddressAnalyzer previewAddressAnalyzer;

    private final PreviewReverseAccessProbe previewReverseAccessProbe;

    public SystemDiagnosticService(DataSource dataSource, SystemConfigService systemConfigService,
                                   DnsManagementService dnsManagementService, StorageSourceService storageSourceService,
                                   MailConfigService mailConfigService, MailDeliveryService mailDeliveryService,
                                   OnlyOfficeConfigTestService onlyOfficeConfigTestService,
                                   PreviewAddressAnalyzer previewAddressAnalyzer,
                                   PreviewReverseAccessProbe previewReverseAccessProbe) {
        this.dataSource = dataSource;
        this.systemConfigService = systemConfigService;
        this.dnsManagementService = dnsManagementService;
        this.storageSourceService = storageSourceService;
        this.mailConfigService = mailConfigService;
        this.mailDeliveryService = mailDeliveryService;
        this.onlyOfficeConfigTestService = onlyOfficeConfigTestService;
        this.previewAddressAnalyzer = previewAddressAnalyzer;
        this.previewReverseAccessProbe = previewReverseAccessProbe;
    }

    /**
     * 编排本次系统诊断的完整探针清单。
     *
     * <p>存储源清单、系统配置和后端地址在此一次性读取并闭包给探针，保证同一次诊断内各项看到的配置一致。</p>
     *
     * @param   request
     *          诊断请求
     * @return  诊断执行计划
     */
    public DiagnosticPlan plan(SystemDiagnosticRequest request) {
        SystemConfigDTO systemConfig = systemConfigService.getSystemConfig();
        String backendAddress = normalizeUrl(systemConfigService.getAxiosFromDomainOrSetting());
        String officeAddress = normalizeUrl(systemConfigService.getOnlyOfficeBackendAddress());
        String browserOrigin = request == null ? null : normalizeUrl(request.getBrowserOrigin());
        List<StorageSource> storageSources = storageSourceService.findAllOrderByOrderNum();

        List<DiagnosticPlan.Probe> probes = new ArrayList<>();
        probes.add(new DiagnosticPlan.Probe("database", CATEGORY_CORE, "数据库", this::checkDatabase));
        probes.add(new DiagnosticPlan.Probe("filesystem", CATEGORY_CORE, "临时目录", this::checkTemporaryDirectory));
        probes.add(new DiagnosticPlan.Probe("tus-storage", CATEGORY_CORE, "上传缓存目录",
                () -> checkTusStorage(systemConfig)));
        probes.add(new DiagnosticPlan.Probe("dns", CATEGORY_NETWORK, "服务器 DNS",
                () -> checkDns(systemConfig)));
        probes.add(new DiagnosticPlan.Probe("mail", CATEGORY_MAIL, "SMTP 连接", this::checkMail));
        probes.add(new DiagnosticPlan.Probe("onlyoffice", CATEGORY_PREVIEW, "OnlyOffice 服务",
                () -> checkOnlyOffice(systemConfig)));
        probes.add(new DiagnosticPlan.Probe("kkfileview", CATEGORY_PREVIEW, "kkFileView 服务",
                () -> checkHttpService("kkFileView 服务", systemConfig.getKkFileViewUrl())));
        probes.add(new DiagnosticPlan.Probe("onlyoffice-topology", CATEGORY_PREVIEW, "OnlyOffice 反向访问",
                () -> checkPreviewTopology("OnlyOffice",
                        systemConfig.getOnlyOfficeUrl(), officeAddress, browserOrigin, true,
                        () -> previewReverseAccessProbe.probeOnlyOffice(systemConfig.getOnlyOfficeUrl(),
                                systemConfig.getOnlyOfficeSecret(), officeAddress))));
        probes.add(new DiagnosticPlan.Probe("kkfileview-topology", CATEGORY_PREVIEW, "kkFileView 反向访问",
                () -> checkPreviewTopology("kkFileView",
                        systemConfig.getKkFileViewUrl(), backendAddress, browserOrigin, false,
                        () -> previewReverseAccessProbe.probeKkFileView(systemConfig.getKkFileViewUrl(),
                                systemConfig.getKkFileViewAccessKey(), backendAddress))));

        for (StorageSource storageSource : storageSources) {
            probes.add(new DiagnosticPlan.Probe("storage-" + storageSource.getId(), CATEGORY_STORAGE,
                    storageSource.getName(), () -> checkStorageSource(storageSource)));
        }

        return new DiagnosticPlan(backendAddress, browserOrigin, List.copyOf(probes));
    }

    /**
     * 执行单个诊断探针，结果的标识、分类和名称取自探针。
     *
     * <p>将探针未处理的异常记为当前诊断项失败，不中断其他诊断。</p>
     *
     * @param   probe
     *          待执行的探针
     * @return  诊断项结果
     */
    public DiagnosticItemResult execute(DiagnosticPlan.Probe probe) {
        DiagnosticItemResult result;
        try {
            result = probe.action().get();
        } catch (Exception e) {
            String reason = safeReason(e);
            log.warn("系统诊断项执行失败, key={}, reason={}", probe.key(), reason);
            result = DiagnosticItemResult.of(DiagnosticStatus.FAILED, "检测失败: " + reason, 0);
        }
        result.setKey(probe.key());
        result.setCategory(probe.category());
        result.setName(probe.name());
        return result;
    }

    private DiagnosticItemResult checkDatabase() {
        long start = System.currentTimeMillis();
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery("SELECT 1")) {
            if (!resultSet.next() || resultSet.getInt(1) != 1) {
                return DiagnosticItemResult.of(DiagnosticStatus.FAILED, "数据库连接成功，但探测查询返回异常", elapsed(start));
            }
            return DiagnosticItemResult.of(DiagnosticStatus.HEALTHY, "数据库连接和查询正常", elapsed(start))
                    .detail("类型", connection.getMetaData().getDatabaseProductName())
                    .detail("版本", connection.getMetaData().getDatabaseProductVersion());
        } catch (Exception e) {
            return DiagnosticItemResult.of(DiagnosticStatus.FAILED, "数据库访问失败: " + safeReason(e), elapsed(start));
        }
    }

    private DiagnosticItemResult checkTemporaryDirectory() {
        long start = System.currentTimeMillis();
        Path tempDirectory = Paths.get(System.getProperty("java.io.tmpdir")).toAbsolutePath().normalize();
        Path probeFile = null;
        try {
            probeFile = Files.createTempFile(tempDirectory, "zfile-diagnostic-", ".tmp");
            FileStore fileStore = Files.getFileStore(tempDirectory);
            long usableMb = fileStore.getUsableSpace() / 1024 / 1024;
            DiagnosticStatus status = usableMb < 100 ? DiagnosticStatus.WARNING : DiagnosticStatus.HEALTHY;
            String message = usableMb < 100
                    ? "临时目录可写，但剩余空间不足 100 MB"
                    : "临时目录可写，剩余空间正常";
            return DiagnosticItemResult.of(status, message, elapsed(start))
                    .detail("路径", tempDirectory)
                    .detail("可用空间", usableMb + " MB");
        } catch (Exception e) {
            return DiagnosticItemResult.of(DiagnosticStatus.FAILED, "临时目录不可写: " + safeReason(e), elapsed(start))
                    .detail("路径", tempDirectory);
        } finally {
            if (probeFile != null) {
                try {
                    Files.deleteIfExists(probeFile);
                } catch (Exception e) {
                    log.warn("系统诊断临时文件清理失败, path={}, reason={}", probeFile, safeReason(e));
                }
            }
        }
    }

    private DiagnosticItemResult checkTusStorage(SystemConfigDTO systemConfig) {
        long start = System.currentTimeMillis();
        TusStorageStatusResult storageStatus = TusStorageInspector.inspect(systemConfig.getTusStoragePath());
        DiagnosticItemResult result = storageStatus.available()
                ? DiagnosticItemResult.of(DiagnosticStatus.HEALTHY, "上传缓存目录可写", elapsed(start))
                : DiagnosticItemResult.of(DiagnosticStatus.FAILED, "上传缓存目录不可用，本地及代理上传将失败: " + storageStatus.reason(),
                        elapsed(start));
        Long usableSpace = storageStatus.usableSpace();
        return result.detail("路径", storageStatus.storagePath())
                .detail("来源", storageStatus.usingDefault() ? "默认目录" : "上传设置")
                .detail("运行账户", storageStatus.runAsUser())
                .detail("可用空间", usableSpace == null ? null : usableSpace / 1024 / 1024 + " MB");
    }

    private DiagnosticItemResult checkDns(SystemConfigDTO systemConfig) {
        long start = System.currentTimeMillis();
        DnsTestRequest request = new DnsTestRequest();
        request.setDomain("www.zfile.vip");
        request.setCustomDnsServer(systemConfig.getCustomDnsServer());
        request.setMode(systemConfig.getDnsMode() == DnsModeEnum.CUSTOM
                && StringUtils.isNotBlank(systemConfig.getCustomDnsServer())
                ? DnsTestModeEnum.BOTH : DnsTestModeEnum.SYSTEM);
        DnsCheckResult checkResult = dnsManagementService.testDns(request);
        DiagnosticStatus status = switch (String.valueOf(checkResult.getStatus()).toLowerCase()) {
            case "success" -> DiagnosticStatus.HEALTHY;
            case "warn" -> DiagnosticStatus.WARNING;
            default -> DiagnosticStatus.FAILED;
        };
        return DiagnosticItemResult.of(status, checkResult.getMessage(), elapsed(start))
                .detail("测试域名", checkResult.getDomain())
                .detail("DNS 模式", request.getMode().getValue())
                .detail("自定义 DNS", checkResult.getCustomDnsServer());
    }

    private DiagnosticItemResult checkMail() {
        MailConfigResult configResult = mailConfigService.getConfigResult();
        if (!Boolean.TRUE.equals(configResult.getConfigured())) {
            return DiagnosticItemResult.of(DiagnosticStatus.SKIPPED, "邮件服务未配置", 0);
        }
        long start = System.currentTimeMillis();
        MailConfig config = mailConfigService.getConfig();
        try {
            mailDeliveryService.testConnection(config);
            return DiagnosticItemResult.of(DiagnosticStatus.HEALTHY, "SMTP 连接和认证正常，未发送测试邮件", elapsed(start))
                    .detail("服务器", config.getHost() + ":" + config.getPort())
                    .detail("安全模式", config.getSecurityMode());
        } catch (Exception e) {
            return DiagnosticItemResult.of(DiagnosticStatus.FAILED, safeReason(e), elapsed(start))
                    .detail("服务器", config.getHost() + ":" + config.getPort());
        }
    }

    private DiagnosticItemResult checkOnlyOffice(SystemConfigDTO systemConfig) {
        if (StringUtils.isBlank(systemConfig.getOnlyOfficeUrl())) {
            return DiagnosticItemResult.of(DiagnosticStatus.SKIPPED, "OnlyOffice 未配置", 0);
        }
        OnlyOfficeConfigTestResult testResult = onlyOfficeConfigTestService.test(
                systemConfig.getOnlyOfficeUrl(), systemConfig.getOnlyOfficeSecret());
        DiagnosticStatus status;
        if (testResult.isSuccess()) {
            status = DiagnosticStatus.HEALTHY;
        } else if (!testResult.isUrlReachable() || Boolean.FALSE.equals(testResult.getSecretValid())) {
            status = DiagnosticStatus.FAILED;
        } else {
            status = DiagnosticStatus.WARNING;
        }
        return DiagnosticItemResult.of(status, testResult.getMessage(), testResult.getCostMs())
                .detail("服务地址", safeUrl(systemConfig.getOnlyOfficeUrl()))
                .detail("说明", LogSanitizer.sanitizeUrlQuery(testResult.getSuggestion()))
                .detail("版本", testResult.getVersion())
                .detail("JWT", testResult.getJwtEnabled());
    }

    private DiagnosticItemResult checkHttpService(String name, String rawUrl) {
        if (StringUtils.isBlank(rawUrl)) {
            return DiagnosticItemResult.of(DiagnosticStatus.SKIPPED, name + "未配置", 0);
        }
        URI uri = UrlUtils.parseHttpUri(rawUrl.trim());
        if (uri == null) {
            return DiagnosticItemResult.of(DiagnosticStatus.FAILED, "服务地址不是有效的 HTTP/HTTPS URL", 0);
        }

        RestClientHandle handle = RestClientSupport.createHandle(builder -> builder
                .connectTimeout(Duration.ofSeconds(5))
                .readTimeout(Duration.ofSeconds(8))
                .followRedirects(true));
        long start = System.currentTimeMillis();
        try {
            ResponseEntity<Void> response = handle.getRestClient().get().uri(uri).retrieve().toBodilessEntity();
            return DiagnosticItemResult.of(DiagnosticStatus.HEALTHY, "服务地址可达", elapsed(start))
                    .detail("服务地址", safeUrl(rawUrl))
                    .detail("HTTP 状态", response.getStatusCode().value());
        } catch (RestClientResponseException e) {
            return DiagnosticItemResult.of(DiagnosticStatus.WARNING, "服务地址可达，但返回 HTTP " + e.getStatusCode().value(), elapsed(start))
                    .detail("服务地址", safeUrl(rawUrl))
                    .detail("HTTP 状态", e.getStatusCode().value());
        } catch (ResourceAccessException e) {
            return DiagnosticItemResult.of(DiagnosticStatus.FAILED, "服务地址无法连接: " + safeReason(e), elapsed(start))
                    .detail("服务地址", safeUrl(rawUrl));
        } catch (Exception e) {
            return DiagnosticItemResult.of(DiagnosticStatus.FAILED, "服务检测失败: " + safeReason(e), elapsed(start))
                    .detail("服务地址", safeUrl(rawUrl));
        }
    }

    /**
     * 检测预览服务能否回连 ZFile，以实际请求结果为准，静态地址分析用于解释风险。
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
     *          预览服务是否始终需要回调 ZFile
     * @param   reverseAccessProbe
     *          反向访问实测探针，仅在地址合法时执行
     * @return  诊断项结果
     */
    private DiagnosticItemResult checkPreviewTopology(String serviceName, String serviceUrl,
                                                        String backendUrl, String browserOrigin,
                                                        boolean alwaysRequiresBackend,
                                                        Supplier<ReverseAccessResult> reverseAccessProbe) {
        if (StringUtils.isBlank(serviceUrl)) {
            return DiagnosticItemResult.of(DiagnosticStatus.SKIPPED, serviceName + " 未配置", 0);
        }
        long start = System.currentTimeMillis();
        PreviewAddressAnalyzer.PreviewAddressAssessment assessment = previewAddressAnalyzer.assess(
                serviceName, serviceUrl, backendUrl, browserOrigin, alwaysRequiresBackend);

        // 地址本身不合法时没有可探测的目标，直接沿用静态结论
        ReverseAccessResult probeResult = assessment.service().valid() && assessment.backend().valid()
                ? reverseAccessProbe.get() : null;
        DiagnosticStatus status = previewAddressAnalyzer.resolveStatus(
                assessment, probeResult, alwaysRequiresBackend);

        return DiagnosticItemResult.of(status, buildTopologyMessage(serviceName, assessment, probeResult), elapsed(start))
                .detail("实测结果", probeResult == null ? "未实测" : probeResult.message())
                .detail(serviceName + " 回连来源", probeResult == null ? null : probeResult.sourceAddress())
                .detail("ZFile 地址", normalizeUrl(backendUrl))
                .detail(serviceName + " 地址", safeUrl(serviceUrl))
                .detail("ZFile 地址类型", assessment.backend().scope())
                .detail(serviceName + " 地址类型", assessment.service().scope())
                .detail("ZFile 解析结果", assessment.backend().resolvedAddresses());
    }

    private String buildTopologyMessage(String serviceName,
                                         PreviewAddressAnalyzer.PreviewAddressAssessment assessment,
                                         ReverseAccessResult probeResult) {
        if (probeResult == null) {
            return assessment.message();
        }
        return switch (probeResult.outcome()) {
            case CONFIRMED -> "已实测确认 " + serviceName + " 能反向访问 ZFile"
                    + (assessment.status() == DiagnosticStatus.HEALTHY
                    ? "" : "；静态分析仍提示: " + assessment.message());
            case REJECTED -> serviceName + " 实测无法访问 ZFile 地址；" + assessment.message();
            case INCONCLUSIVE -> "未能实测确认 " + serviceName
                    + " 的反向访问（服务未在探测窗口内回连）；" + assessment.message();
            case UNAVAILABLE -> assessment.message();
        };
    }

    private DiagnosticItemResult checkStorageSource(StorageSource storageSource) {
        if (!Boolean.TRUE.equals(storageSource.getEnable())) {
            return DiagnosticItemResult.of(DiagnosticStatus.SKIPPED, "存储源未启用", 0)
                    .detail("类型", storageSource.getType().getDescription())
                    .detail("标识", storageSource.getKey());
        }
        long start = System.currentTimeMillis();
        try {
            StorageSourceContext.getByStorageId(storageSource.getId()).testConnection();
            return DiagnosticItemResult.of(DiagnosticStatus.HEALTHY, "根目录读取正常", elapsed(start))
                    .detail("类型", storageSource.getType().getDescription())
                    .detail("标识", storageSource.getKey());
        } catch (Exception e) {
            return DiagnosticItemResult.of(DiagnosticStatus.FAILED, safeReason(e), elapsed(start))
                    .detail("类型", storageSource.getType().getDescription())
                    .detail("标识", storageSource.getKey());
        }
    }

    private long elapsed(long start) {
        return System.currentTimeMillis() - start;
    }

    private String safeReason(Throwable throwable) {
        return LogSanitizer.sanitizeUrlQuery(ExceptionMessageUtils.rootCauseSummary(throwable));
    }

    private String safeUrl(String rawUrl) {
        if (StringUtils.isBlank(rawUrl)) {
            return rawUrl;
        }
        try {
            URI uri = URI.create(rawUrl.trim());
            return new URI(uri.getScheme(), null, uri.getHost(), uri.getPort(), uri.getPath(), null, null).toString();
        } catch (Exception e) {
            return "地址格式错误";
        }
    }

    private String normalizeUrl(String rawUrl) {
        return rawUrl == null ? null : StringUtils.trimEndSlashes(rawUrl.trim());
    }

}