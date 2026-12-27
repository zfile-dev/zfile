package im.zhaojun.zfile.module.mcp.tool;

import im.zhaojun.zfile.core.exception.ErrorCode;
import im.zhaojun.zfile.core.exception.core.BizException;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.config.model.dto.SystemConfigDTO;
import im.zhaojun.zfile.module.config.service.SystemConfigService;
import im.zhaojun.zfile.module.diagnostic.service.PreviewReverseAccessProbe;
import im.zhaojun.zfile.module.mcp.McpInput;
import im.zhaojun.zfile.module.mcp.McpLicenseTier;
import im.zhaojun.zfile.module.mcp.McpProtocolHandler.InvalidArguments;
import im.zhaojun.zfile.module.mcp.McpToolDefinition;
import im.zhaojun.zfile.module.mcp.extension.McpConfigSectionContributor;
import im.zhaojun.zfile.module.mcp.extension.McpConfigSectionContributor.Section;
import im.zhaojun.zfile.module.mcp.extension.McpLicenseEvaluator;
import im.zhaojun.zfile.module.mcp.extension.McpLogSourceContributor;
import im.zhaojun.zfile.module.mcp.extension.McpLogSourceContributor.Source;
import im.zhaojun.zfile.module.mcp.extension.McpToolContributor;
import im.zhaojun.zfile.module.monitor.service.BuildInfoProvider;
import im.zhaojun.zfile.module.onlyoffice.model.result.OnlyOfficeConfigTestResult;
import im.zhaojun.zfile.module.onlyoffice.service.OnlyOfficeConfigTestService;
import im.zhaojun.zfile.module.storage.model.entity.StorageSource;
import im.zhaojun.zfile.module.storage.service.StorageSourceService;
import im.zhaojun.zfile.module.user.service.UserLicensePolicy;
import org.springframework.stereotype.Component;
import tools.jackson.databind.node.ObjectNode;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static im.zhaojun.zfile.module.mcp.McpInput.input;
import static im.zhaojun.zfile.module.mcp.McpInput.optionalObject;
import static im.zhaojun.zfile.module.mcp.McpInput.optionalString;
import static im.zhaojun.zfile.module.mcp.McpInput.rejectUnexpectedFields;
import static im.zhaojun.zfile.module.mcp.McpInput.requireObject;
import static im.zhaojun.zfile.module.mcp.McpInput.requireString;
import static im.zhaojun.zfile.module.mcp.McpScope.ADMIN_READ;
import static im.zhaojun.zfile.module.mcp.McpScope.ADMIN_WRITE;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.ok;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.readTool;
import static im.zhaojun.zfile.module.mcp.tool.McpToolFactory.writeTool;

/**
 * 系统概览、配置分组、日志查询与预览服务连通性测试工具。
 * 在启动期索引全部配置分组与日志来源，拒绝重名声明与永久禁写字段；列举和调用时按当前请求动态鉴权。
 */
@Component
class McpSystemTools implements McpToolContributor {

    /** MCP 永久禁止写入的系统配置字段，任何配置分组贡献者声明它们均会在启动期失败。 */
    private static final Set<String> FORBIDDEN_CONFIG_FIELDS = Set.of(
            "authCode", "mcpEnabled", "mcpScopes", "mcpAccessPolicy", "mcpAuditMode", "mcpAuditRetentionDays",
            "twoFactorEnable", "passwordLoginEnable", "passkeyEnable", "passkeyAutoLogin");

    private final Map<String, Section> sectionIndex;

    private final Map<String, Source> logSourceIndex;

    private final McpLicenseEvaluator licenseEvaluator;

    private final SystemConfigService systemConfigService;

    private final BuildInfoProvider buildInfoProvider;

    private final StorageSourceService storageSourceService;

    private final UserLicensePolicy userLicensePolicy;

    private final OnlyOfficeConfigTestService onlyOfficeConfigTestService;

    private final PreviewReverseAccessProbe previewReverseAccessProbe;

    McpSystemTools(List<McpConfigSectionContributor> sectionContributors,
                   List<McpLogSourceContributor> logSourceContributors,
                   McpLicenseEvaluator licenseEvaluator,
                   SystemConfigService systemConfigService,
                   BuildInfoProvider buildInfoProvider,
                   StorageSourceService storageSourceService,
                   UserLicensePolicy userLicensePolicy,
                   OnlyOfficeConfigTestService onlyOfficeConfigTestService,
                   PreviewReverseAccessProbe previewReverseAccessProbe) {
        this.sectionIndex = indexSections(sectionContributors);
        this.logSourceIndex = indexLogSources(logSourceContributors);
        this.licenseEvaluator = licenseEvaluator;
        this.systemConfigService = systemConfigService;
        this.buildInfoProvider = buildInfoProvider;
        this.storageSourceService = storageSourceService;
        this.userLicensePolicy = userLicensePolicy;
        this.onlyOfficeConfigTestService = onlyOfficeConfigTestService;
        this.previewReverseAccessProbe = previewReverseAccessProbe;
    }

    @Override
    public List<McpToolDefinition> tools() {
        return List.of(
                readTool("system_overview", "查看站点名称、版本、存储源数量、用户数量与 MCP 授权状态",
                        ADMIN_READ, input(), this::overview),
                readTool("config_get", "读取指定配置分组的当前配置（密钥仅返回配置状态）",
                        ADMIN_READ, this::configGetInput, this::getConfig),
                writeTool("config_patch", "局部更新指定配置分组中显式提交的 fields 字段",
                        ADMIN_WRITE, this::configPatchInput, this::patchConfig),
                readTool("logs_query", "按 source 选择 query 分支。登录和下载文本默认模糊匹配，日期与精确时间互斥。统计用 logs_stats",
                        ADMIN_READ, this::logsQueryInput, this::queryLogs),
                writeTool("preview_test", "测试 OnlyOffice 或 kkFileView 服务连通性。saved 使用已保存配置，draft 需传 url 与可选 secret",
                        ADMIN_WRITE, previewTestInput(), this::testPreview));
    }

    private McpInput configGetInput() {
        List<String> visibleSections = visibleSections().stream().map(Section::name).toList();
        return input()
                .licensedChoice("section", "配置分组名称", visibleSections)
                .required("section");
    }

    private McpInput configPatchInput() {
        List<Section> visible = visibleSections();
        List<String> visibleNames = visible.stream().map(Section::name).toList();
        List<McpInput> fieldBranches = visible.stream().map(Section::writableInput).toList();
        return input()
                .licensedChoice("section", "要更新的配置分组名称", visibleNames)
                .anyOfObject("fields", "要局部更新的配置字段对象，按 section 对应各分支的可写字段", fieldBranches)
                .required("section", "fields")
                .validateBranch(args -> requireSection(args).writableInput().validate(requireObject(args, "fields"), "fields"));
    }

    private McpInput logsQueryInput() {
        List<Source> visible = visibleLogSources();
        List<String> visibleNames = visible.stream().map(Source::name).toList();
        List<McpInput> queryBranches = visible.stream()
                .map(Source::queryInput)
                .filter(schema -> schema != null)
                .toList();
        return input()
                .licensedChoice("source", "日志来源", visibleNames)
                .anyOfObject("query", "对应来源的分页与筛选条件", queryBranches)
                .required("source");
    }

    private static McpInput previewTestInput() {
        return input()
                .choice("service", "预览服务类型", "onlyoffice", "kkfileview")
                .choice("mode", "配置来源：saved 使用已保存配置，draft 使用临时传入地址", "saved", "draft")
                .nonBlankString("url", "仅 draft 模式必填：预览服务地址")
                .string("secret", "仅 draft 模式可选：OnlyOffice JWT Secret 或 kkFileView AccessKey")
                .required("service", "mode")
                .validateBranch(args -> {
                    if ("saved".equals(requireString(args, "mode"))) {
                        rejectUnexpectedFields(args, "service", "mode");
                    } else {
                        requireString(args, "url");
                    }
                });
    }

    private Object overview(ObjectNode arguments) {
        SystemConfigDTO config = systemConfigService.getSystemConfig();
        List<StorageSource> storageSources = storageSourceService.findAllOrderByOrderNum();
        long enabledCount = storageSources.stream().filter(source -> Boolean.TRUE.equals(source.getEnable())).count();
        ObjectNode result = JsonUtil.createObject()
                .put("siteName", config.getSiteName())
                .put("version", buildInfoProvider.get().getVersion())
                .put("storageCount", storageSources.size())
                .put("enabledStorageCount", enabledCount)
                .put("userCount", userLicensePolicy.countBusinessUsers());
        result.set("scopes", JsonUtil.toJsonNode(config.getMcpScopes()));
        result.set("unlockedCapabilities", JsonUtil.toJsonNode(licenseEvaluator.unlockedCapabilities()));
        return result;
    }

    private Object getConfig(ObjectNode arguments) {
        return requireSection(arguments).read().get();
    }

    private Object patchConfig(ObjectNode arguments) {
        sectionIndex.get(requireString(arguments, "section")).patch().accept(requireObject(arguments, "fields"));
        return ok();
    }

    private Object queryLogs(ObjectNode arguments) {
        Source source = requireLogSource(arguments);
        rejectUnexpectedFields(arguments, "source", "query");
        ObjectNode query = optionalObject(arguments, "query");
        if (query == null) {
            query = JsonUtil.createObject();
        }
        if (source.queryInput() != null) {
            source.queryInput().validate(query, "query");
        }
        return source.query().apply(query);
    }

    private Object testPreview(ObjectNode arguments) {
        String service = requireString(arguments, "service");
        String mode = requireString(arguments, "mode");
        boolean onlyOffice = "onlyoffice".equals(service);
        String url;
        String secret;
        if ("saved".equals(mode)) {
            SystemConfigDTO config = systemConfigService.getSystemConfig();
            url = onlyOffice ? config.getOnlyOfficeUrl() : config.getKkFileViewUrl();
            secret = onlyOffice ? config.getOnlyOfficeSecret() : config.getKkFileViewAccessKey();
        } else {
            url = requireString(arguments, "url");
            secret = optionalString(arguments, "secret", null);
        }
        if (onlyOffice) {
            OnlyOfficeConfigTestResult testResult = onlyOfficeConfigTestService.test(url, secret);
            ObjectNode response = (ObjectNode) JsonUtil.toJsonNode(testResult);
            response.put("service", "onlyoffice");
            response.put("outcome", testResult.isSuccess() ? "OK" : "FAILED");
            return response;
        }
        var probeResult = previewReverseAccessProbe.probeKkFileView(url, secret, systemConfigService.getAxiosFromDomainOrSetting());
        return JsonUtil.createObject()
                .put("service", "kkfileview")
                .put("success", "REACHABLE".equals(probeResult.outcome().name()))
                .put("outcome", probeResult.outcome().name())
                .put("message", probeResult.message())
                .put("sourceAddress", probeResult.sourceAddress())
                .put("costMs", probeResult.costMs());
    }

    private List<Section> visibleSections() {
        return sectionIndex.values().stream()
                .filter(section -> licenseEvaluator.satisfies(section.requiredTier()))
                .toList();
    }

    private List<Source> visibleLogSources() {
        return logSourceIndex.values().stream()
                .filter(source -> licenseEvaluator.satisfies(source.requiredTier()))
                .toList();
    }

    private Section requireSection(ObjectNode arguments) {
        String name = requireString(arguments, "section");
        Section section = sectionIndex.get(name);
        if (section == null) {
            String allowed = visibleSections().stream().map(Section::name).collect(Collectors.joining(", "));
            throw InvalidArguments.invalid("section", "参数 section 取值无效，允许值：" + allowed);
        }
        requireLicense(section.requiredTier());
        return section;
    }

    private Source requireLogSource(ObjectNode arguments) {
        String name = requireString(arguments, "source");
        Source source = logSourceIndex.get(name);
        if (source == null) {
            String allowed = visibleLogSources().stream().map(Source::name).collect(Collectors.joining(", "));
            throw InvalidArguments.invalid("source", "参数 source 取值无效，允许值：" + allowed);
        }
        requireLicense(source.requiredTier());
        return source;
    }

    private void requireLicense(McpLicenseTier tier) {
        if (!licenseEvaluator.satisfies(tier)) {
            throw new BizException(ErrorCode.BIZ_FORBIDDEN, "当前授权不支持此操作");
        }
    }

    private static Map<String, Section> indexSections(List<McpConfigSectionContributor> contributors) {
        Map<String, Section> indexed = new LinkedHashMap<>();
        for (McpConfigSectionContributor contributor : contributors) {
            for (Section section : contributor.sections()) {
                for (String field : section.writableInput().fieldNames()) {
                    if (FORBIDDEN_CONFIG_FIELDS.contains(field)) {
                        throw new IllegalStateException("MCP 配置分组 " + section.name() + " 不允许声明禁写字段：" + field);
                    }
                }
                if (indexed.putIfAbsent(section.name(), section) != null) {
                    throw new IllegalStateException("重复 MCP 配置分组：" + section.name());
                }
            }
        }
        return Collections.unmodifiableMap(indexed);
    }

    private static Map<String, Source> indexLogSources(List<McpLogSourceContributor> contributors) {
        Map<String, Source> indexed = new LinkedHashMap<>();
        for (McpLogSourceContributor contributor : contributors) {
            for (Source source : contributor.sources()) {
                if (indexed.putIfAbsent(source.name(), source) != null) {
                    throw new IllegalStateException("重复 MCP 日志来源：" + source.name());
                }
            }
        }
        return Collections.unmodifiableMap(indexed);
    }

}