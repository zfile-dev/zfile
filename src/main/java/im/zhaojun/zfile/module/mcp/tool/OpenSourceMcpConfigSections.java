package im.zhaojun.zfile.module.mcp.tool;

import cn.hutool.core.util.StrUtil;
import im.zhaojun.zfile.core.util.ClientIpUtils;
import im.zhaojun.zfile.core.util.json.JsonUtil;
import im.zhaojun.zfile.module.config.model.dto.LinkExpireDTO;
import im.zhaojun.zfile.module.config.model.request.UpdateAccessSettingRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateGuestConfigRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateLinkSettingRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateShareConfigRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateSecuritySettingRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateSessionConfigRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateSiteSettingRequest;
import im.zhaojun.zfile.module.config.model.request.UpdateUploadSettingRequest;
import im.zhaojun.zfile.module.storage.constant.S3MultipartConstants;
import im.zhaojun.zfile.module.config.model.request.UpdateViewSettingRequest;
import im.zhaojun.zfile.module.config.model.result.AccessConfigResult;
import im.zhaojun.zfile.module.config.model.result.LinkConfigResult;
import im.zhaojun.zfile.module.config.model.result.SiteConfigResult;
import im.zhaojun.zfile.module.config.model.result.ViewConfigResult;
import im.zhaojun.zfile.module.config.service.AdminConfigApplicationService;
import im.zhaojun.zfile.module.mcp.McpInput;
import im.zhaojun.zfile.module.mcp.McpLicenseTier;
import im.zhaojun.zfile.module.mcp.McpProtocolHandler.InvalidArguments;
import im.zhaojun.zfile.module.mcp.extension.McpConfigSectionContributor;
import im.zhaojun.zfile.module.registration.model.request.UpdateRegistrationConfigRequest;
import im.zhaojun.zfile.module.registration.model.result.RegistrationConfigResult;
import im.zhaojun.zfile.module.registration.service.RegistrationConfigService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static im.zhaojun.zfile.module.mcp.McpInput.titled;

/**
 * 开源版后台系统配置分组贡献者。
 * 读侧基于后台 Result 做显式投影（屏蔽密钥与 Pro 专属字段）；写侧通过 {@link McpInput} 声明可写契约并复用
 * {@link AdminConfigApplicationService} / {@link RegistrationConfigService}，不使用反射拷贝。
 */
@Component
@RequiredArgsConstructor
class OpenSourceMcpConfigSections implements McpConfigSectionContributor {

    // 只传秒数时，优先选择能整除的最大单位，月份与年份按前端有效期编辑器的固定天数计算。
    private static final Map<String, Long> EXPIRE_UNITS = new LinkedHashMap<>();

    static {
        EXPIRE_UNITS.put("y", 31536000L);
        EXPIRE_UNITS.put("M", 2592000L);
        EXPIRE_UNITS.put("w", 604800L);
        EXPIRE_UNITS.put("d", 86400L);
        EXPIRE_UNITS.put("h", 3600L);
        EXPIRE_UNITS.put("m", 60L);
        EXPIRE_UNITS.put("s", 1L);
        EXPIRE_UNITS.put("forever", -1L);
    }

    private static final McpInput LINK_EXPIRE_ITEM = titled("linkExpireOption")
            .integer("value", "可选，与 unit 一起提交且须与 seconds 一致，永久为 1", 1, Integer.MAX_VALUE)
            .choice("unit", "可选，按秒数自动换算；m 为分钟，M 为 30 天，y 为 365 天，forever 为永久", EXPIRE_UNITS.keySet())
            .longInt("seconds", "有效期秒数，正整数或 -1（永久）", -1L, Long.MAX_VALUE)
            .required("seconds");

    private static final McpInput SITE_INPUT = titled("site")
            .nonBlankString("siteName", null)
            .string("forceBackendAddress", null)
            .string("frontDomain", null)
            .string("icp", null)
            .string("icpLink", null)
            .bool("loginShowIcp", null)
            .string("siteHomeName", null)
            .string("siteHomeLogo", null)
            .string("siteHomeLogoLink", null)
            .string("siteHomeLogoTargetMode", null)
            .choice("headerLayout", null, "dual", "single")
            .string("faviconUrl", null)
            .string("siteAdminLogoTargetMode", null)
            .bool("siteAdminVersionOpenChangeLog", null)
            .requireNonEmpty();

    private static final McpInput VIEW_INPUT = titled("view")
            .choice("rootViewMode", null, "all", "first", "mixed")
            .bool("fileTreeEnabled", null)
            .bool("favoriteEnabled", null)
            .string("layout", "PC 端页面布局（full 或 center）")
            .string("mobileLayout", "移动端页面布局（full 或 center）")
            .string("tableSize", "列表尺寸（large、default 或 small）")
            .string("customVideoSuffix", null)
            .string("customImageSuffix", null)
            .string("customAudioSuffix", null)
            .string("customTextSuffix", null)
            .string("customOfficeSuffix", null)
            .string("customKkFileViewSuffix", null)
            .string("previewerPriority", "预览器优先级 JSON 字符串")
            .bool("showAnnouncement", null)
            .string("announcement", null)
            .string("customCss", null)
            .string("customJs", null)
            .string("loginCustomCss", null)
            .string("loginCustomJs", null)
            .string("adminCustomCss", null)
            .string("adminCustomJs", null)
            .bool("standalonePreview", null)
            .choice("fileClickMode", null, "click", "dbclick")
            .choice("mobileFileClickMode", null, "click", "dbclick")
            .choice("folderClickMode", null, "click", "dbclick")
            .choice("mobileFolderClickMode", null, "click", "dbclick")
            .choice("actionMode", null, "context", "toolbar", "both")
            .choice("mobileActionMode", null, "context", "toolbar", "both")
            .string("onlyOfficeUrl", null)
            .string("onlyOfficeCallbackBaseUrl", null)
            .string("onlyOfficeSecret", "OnlyOffice JWT 密钥（只写）")
            .string("kkFileViewUrl", null)
            .string("kkFileViewOpenMode", "kkFileView 打开方式（iframe 或 newTab）")
            .bool("kkFileViewShowNewTabButton", null)
            .string("kkFileViewAccessKey", "kkFileView 访问密钥（只写）")
            .bool("kkFileViewWatermarkEnabled", null)
            .nonBlankString("kkFileViewWatermarkText", null)
            .integer("maxShowSize", null, 1, Integer.MAX_VALUE)
            .integer("loadMoreSize", null, 1, Integer.MAX_VALUE)
            .bool("autoLoadMore", null)
            .string("defaultSortField", null)
            .string("defaultSortOrder", "默认排序方向（asc 或 desc）")
            .bool("folderFirst", "文件夹始终排在文件前面")
            .bool("defaultSavePwd", null)
            .bool("showFolderPasswordBadge", null)
            .bool("enableNormalDownloadConfirm", null)
            .bool("enablePackageDownloadConfirm", null)
            .bool("enableBatchDownloadConfirm", null)
            .requireNonEmpty();

    private static final McpInput GUEST_INPUT = titled("guest")
            .choice("guestHomepageMode", null, "default", "redirectLogin", "customText", "customHtml")
            .choice("guestHomepageScope", null, "fileHome", "share", "all")
            .string("guestHomepageTitle", null)
            .string("guestHomepageMessage", null)
            .bool("guestHomepageShowLoginButton", null)
            .string("guestIndexHtml", null)
            .requireNonEmpty();

    private static final McpInput ACCESS_INPUT = titled("access")
            .string("accessIpBlocklist", "访问 IP 黑名单，换行分隔")
            .string("accessUaBlocklist", "访问 UA 黑名单，换行分隔")
            .string("customClientIpHeaders", "自定义客户端真实 IP 请求头，换行分隔")
            .string("trustedProxyCidrs", "可信代理 IP/CIDR，换行分隔")
            .requireNonEmpty();

    private static final McpInput SECURITY_INPUT = titled("security")
            .bool("showLogin", "是否在首页显示登录入口")
            .string("secureLoginEntry", null)
            .bool("loginTurnstileEnable", null)
            .string("loginTurnstileSiteKey", null)
            .string("loginTurnstileSecretKey", "登录 Turnstile Secret Key（只写）")
            .bool("clearLoginTurnstileSecretKey", "是否清空登录 Turnstile Secret Key（只写）")
            .string("loginTurnstileToken", "修改启用中 Turnstile 时的验证 Token（只写）")
            .choice("loginCaptchaMode", null, "off", "always", "afterFailures")
            .integer("loginCaptchaFailThreshold", null, 1, 99)
            .integer("loginCaptchaResetWindowMinutes", null, 1, 1440)
            .bool("loginIpLockEnabled", null)
            .integer("loginIpFailThreshold", null, 1, 999)
            .integer("loginIpFailWindowMinutes", null, 1, 1440)
            .integer("loginIpLockMinutes", null, 1, 10080)
            .integer("passwordMinStrength", "密码最低强度（1=较弱，2=中等，3=较强）", 1, 3)
            .integer("passwordExpireDays", "密码过期天数（0 表示不限）", 0, 3650)
            .integer("passwordHistoryCount", "密码历史不可重复次数（0 表示不校验）", 0, 24)
            .integer("passwordMinLength", null, 4, 128)
            .bool("passwordChangeLogoutSessions", null)
            .requireNonEmpty();

    private static final McpInput REGISTRATION_INPUT = titled("registration")
            .bool("registrationTurnstileEnabled", null)
            .string("registrationTurnstileSiteKey", null)
            .string("registrationTurnstileSecretKey", "注册 Turnstile Secret Key（只写）")
            .bool("clearRegistrationTurnstileSecretKey", "是否清空注册 Turnstile Secret Key（只写）")
            .string("registrationTurnstileToken", "修改启用中注册 Turnstile 时的验证 Token（只写）")
            .requireNonEmpty();

    private static final McpInput SESSION_INPUT = titled("session")
            .integerArray("sessionExpireOptions", "会话有效期可选项（分钟），0 表示仅本次，-1 表示永不过期")
            .integer("sessionExpireDefault", "默认会话有效期（分钟），必须在可选项中", -1, Integer.MAX_VALUE)
            .requireNonEmpty();

    private static final McpInput SHARE_INPUT = titled("share")
            .integerArray("shareExpireOptions", "可选期限，单位分钟；-1 永久，-2 自定义")
            .integer("shareExpireDefault", "默认期限，必须是可选项，不能为 -2", -1, Integer.MAX_VALUE)
            .bool("shareAllowAnonymous", "允许未登录访客访问分享")
            .requireNonEmpty();

    private static final McpInput LINK_INPUT = titled("link")
            .bool("recordDirectLinkDownloadLog", null)
            .bool("recordShortLinkDownloadLog", null)
            .bool("recordProxyDownloadLog", null)
            .bool("recordFrontendDownloadLog", null)
            .bool("recordPreviewLog", null)
            .bool("allowActiveContentPreview", "是否允许在线预览 HTML/SVG 等可执行内容")
            .choice("refererType", null, "off", "white_list", "black_list")
            .bool("refererAllowEmpty", null)
            .string("refererValue", null)
            .string("directLinkPrefix", null)
            .bool("showShortLink", null)
            .bool("showPathLink", null)
            .integer("linkLimitSecond", "单 IP 请求统计窗口（秒）", 0, Integer.MAX_VALUE)
            .integer("linkDownloadLimit", "单 IP 请求上限（直链和短链合计）", 0, Integer.MAX_VALUE)
            .objectArray("linkExpireTimes", "短链有效期选项列表", LINK_EXPIRE_ITEM)
            .requireNonEmpty();

    private static final McpInput UPLOAD_INPUT = titled("upload")
            .string("tusStoragePath", "tus 上传缓存目录")
            .longInt("tusUploadExpiration", "tus 上传会话过期时间（毫秒）", 1L, Long.MAX_VALUE)
            .integer("tusChunkSize", "tus 上传分片大小（字节）", 1, Integer.MAX_VALUE)
            .longInt("tusMaxUploadSize", "tus 单文件最大上传大小（字节）", 1L, Long.MAX_VALUE)
            .integer("maxFileUploads", "最大同时上传文件数", 1, Integer.MAX_VALUE)
            .integer("onedriveChunkSize", "OneDrive 上传分片大小（字节）", 1, Integer.MAX_VALUE)
            .integer("s3ChunkSize", "S3 上传分片大小（字节）", (int) S3MultipartConstants.MIN_PART_SIZE, Integer.MAX_VALUE)
            .integer("upyunChunkSize", "又拍云上传分片大小（字节）", 1, Integer.MAX_VALUE)
            .string("uploadIgnorePatterns", "上传忽略文件规则，换行分隔")
            .requireNonEmpty();

    private final AdminConfigApplicationService adminConfigApplicationService;

    private final RegistrationConfigService registrationConfigService;

    private final McpRequestBinding requestBinding;

    @Override
    public List<Section> sections() {
        return List.of(
                new Section("site", "站点基础信息、域名与备案配置", McpLicenseTier.OPEN_SOURCE,
                        SITE_INPUT, this::readSite, this::patchSite),
                new Section("view", "前台显示、自定义样式脚本与预览服务配置", McpLicenseTier.OPEN_SOURCE,
                        VIEW_INPUT, this::readView, this::patchView),
                new Section("guest", "访客首页策略与自定义展示配置", McpLicenseTier.OPEN_SOURCE,
                        GUEST_INPUT, this::readGuest, this::patchGuest),
                new Section("access", "IP/UA 黑名单与可信代理客户端 IP 配置", McpLicenseTier.OPEN_SOURCE,
                        ACCESS_INPUT, this::readAccess, this::patchAccess),
                new Section("security", "登录入口、验证码、Turnstile、密码策略（2FA 与 Passkey 只读）",
                        McpLicenseTier.OPEN_SOURCE, SECURITY_INPUT, this::readSecurity, this::patchSecurity),
                new Section("registration", "注册 Turnstile 防护配置", McpLicenseTier.OPEN_SOURCE,
                        REGISTRATION_INPUT, this::readRegistration, this::patchRegistration),
                new Section("session", "登录会话有效期选项与默认时长", McpLicenseTier.OPEN_SOURCE,
                        SESSION_INPUT, this::readSession, this::patchSession),
                new Section("share", "分享有效期和匿名访问", McpLicenseTier.OPEN_SOURCE,
                        SHARE_INPUT, () -> JsonUtil.toJsonNode(adminConfigApplicationService.getShareConfig()), this::patchShare),
                new Section("link", "直链、短链防盗链与下载日志记录开关", McpLicenseTier.OPEN_SOURCE,
                        LINK_INPUT, this::readLink, this::patchLink),
                new Section("upload", "分片上传、并发与忽略规则配置", McpLicenseTier.OPEN_SOURCE,
                        UPLOAD_INPUT, this::readUpload, this::patchUpload));
    }

    private JsonNode readSite() {
        SiteConfigResult result = adminConfigApplicationService.getSiteConfig();
        ObjectNode node = (ObjectNode) JsonUtil.toJsonNode(result);
        // Pro 版权字段与归属 view 分组的收藏开关不混入公共 site 投影。
        node.remove(List.of("loginCopyright", "homeCopyright", "favoriteEnabled"));
        return node;
    }

    private void patchSite(ObjectNode fields) {
        UpdateSiteSettingRequest request = requestBinding.read(fields, UpdateSiteSettingRequest.class, "fields");
        requestBinding.validateProperties(request, fields.propertyNames(), "fields");
        adminConfigApplicationService.updateSiteSetting(request);
    }

    private JsonNode readView() {
        ViewConfigResult result = adminConfigApplicationService.getViewConfig();
        ObjectNode node = (ObjectNode) JsonUtil.toJsonNode(result);
        // OnlyOffice 历史字段归独立 Pro 分组；预览服务密钥在读侧只暴露配置状态。
        node.remove(List.of(
                "onlyOfficeHistoryEnabled",
                "onlyOfficeHistoryDirName",
                "onlyOfficeHistoryDirVisible",
                "onlyOfficeHistoryRetentionVersions",
                "onlyOfficeHistoryRetentionDays",
                "onlyOfficeSecret",
                "kkFileViewAccessKey"));
        node.put("onlyOfficeSecretConfigured", StrUtil.isNotBlank(result.getOnlyOfficeSecret()));
        node.put("kkFileViewAccessKeyConfigured", StrUtil.isNotBlank(result.getKkFileViewAccessKey()));
        return node;
    }

    private void patchView(ObjectNode fields) {
        UpdateViewSettingRequest request = requestBinding.read(fields, UpdateViewSettingRequest.class, "fields");
        requestBinding.validateProperties(request, fields.propertyNames(), "fields");
        adminConfigApplicationService.updateViewSetting(request);
    }

    private JsonNode readGuest() {
        return JsonUtil.toJsonNode(adminConfigApplicationService.getGuestConfig());
    }

    private void patchGuest(ObjectNode fields) {
        UpdateGuestConfigRequest request = requestBinding.read(fields, UpdateGuestConfigRequest.class, "fields");
        requestBinding.validateProperties(request, fields.propertyNames(), "fields");
        adminConfigApplicationService.updateGuestSetting(request);
    }

    private JsonNode readAccess() {
        AccessConfigResult result = adminConfigApplicationService.getAccessConfig();
        ObjectNode node = JsonUtil.createObject();
        node.put("accessIpBlocklist", result.getAccessIpBlocklist());
        node.put("accessUaBlocklist", result.getAccessUaBlocklist());
        node.put("customClientIpHeaders", result.getCustomClientIpHeaders());
        node.put("trustedProxyCidrs", result.getTrustedProxyCidrs());
        return node;
    }

    private void patchAccess(ObjectNode fields) {
        UpdateAccessSettingRequest request = requestBinding.read(fields, UpdateAccessSettingRequest.class, "fields");
        requestBinding.validateProperties(request, fields.propertyNames(), "fields");
        adminConfigApplicationService.updateAccessSetting(request, currentHttpRequest());
    }

    private JsonNode readSecurity() {
        return JsonUtil.toJsonNode(adminConfigApplicationService.getSecurityConfig());
    }

    private void patchSecurity(ObjectNode fields) {
        UpdateSecuritySettingRequest request = requestBinding.read(fields, UpdateSecuritySettingRequest.class, "fields");
        requestBinding.validateProperties(request, fields.propertyNames(), "fields");
        adminConfigApplicationService.updateSecuritySetting(request, ClientIpUtils.getClientIp(currentHttpRequest()));
    }

    private JsonNode readRegistration() {
        RegistrationConfigResult config = registrationConfigService.getAdminConfig();
        ObjectNode node = JsonUtil.createObject();
        node.put("registrationTurnstileEnabled", config.getRegistrationTurnstileEnabled());
        node.put("registrationTurnstileSiteKey", config.getRegistrationTurnstileSiteKey());
        node.put("registrationTurnstileSecretConfigured", config.getRegistrationTurnstileSecretConfigured());
        return node;
    }

    private void patchRegistration(ObjectNode fields) {
        UpdateRegistrationConfigRequest request = requestBinding.read(fields, UpdateRegistrationConfigRequest.class, "fields");
        requestBinding.validateProperties(request, fields.propertyNames(), "fields");
        registrationConfigService.updateConfig(request, ClientIpUtils.getClientIp(currentHttpRequest()));
    }

    private JsonNode readSession() {
        return JsonUtil.toJsonNode(adminConfigApplicationService.getSessionConfig());
    }

    private void patchSession(ObjectNode fields) {
        UpdateSessionConfigRequest request = requestBinding.read(fields, UpdateSessionConfigRequest.class, "fields");
        requestBinding.validateProperties(request, fields.propertyNames(), "fields");
        adminConfigApplicationService.updateSessionSetting(request);
    }

    private void patchShare(ObjectNode fields) {
        var request = requestBinding.read(fields, UpdateShareConfigRequest.class, "fields");
        if (!fields.has("shareExpireOptions") && !fields.has("shareExpireDefault")) {
            adminConfigApplicationService.updateShareAccess(request.getShareAllowAnonymous());
            return;
        }
        if (request.getShareExpireOptions() == null || request.getShareExpireDefault() == null) {
            var previous = adminConfigApplicationService.getShareConfig();
            if (request.getShareExpireOptions() == null) {
                request.setShareExpireOptions(previous.getShareExpireOptions());
            }
            if (request.getShareExpireDefault() == null) {
                request.setShareExpireDefault(previous.getShareExpireDefault());
            }
        }
        adminConfigApplicationService.updateShareConfig(requestBinding.validate(request));
    }

    private JsonNode readLink() {
        LinkConfigResult result = adminConfigApplicationService.getLinkConfig();
        ObjectNode node = (ObjectNode) JsonUtil.toJsonNode(result);
        node.remove(List.of("downloadTrendHideEmpty", "downloadTrendSmooth"));
        return node;
    }

    private void patchLink(ObjectNode fields) {
        UpdateLinkSettingRequest request = requestBinding.read(fields, UpdateLinkSettingRequest.class, "fields");
        requestBinding.validateProperties(request, fields.propertyNames(), "fields");
        if (request.getLinkExpireTimes() != null) {
            request.getLinkExpireTimes().forEach(OpenSourceMcpConfigSections::normalizeExpiry);
        }
        adminConfigApplicationService.updateLinkSetting(request);
    }

    private static void normalizeExpiry(LinkExpireDTO option) {
        long seconds = option.getSeconds();
        if (seconds == 0) {
            return;
        }
        if (option.getUnit() == null && option.getValue() == null) {
            for (var unit : EXPIRE_UNITS.entrySet()) {
                long factor = unit.getValue();
                long count = seconds / factor;
                if (seconds % factor == 0 && count > 0 && count <= Integer.MAX_VALUE) {
                    option.setUnit(unit.getKey());
                    option.setValue((int) count);
                    return;
                }
            }
            throw new InvalidArguments("linkExpireTimes 的秒数过大，无法转换为有效期选项");
        }
        if (option.getUnit() == null || option.getValue() == null
                || option.getValue() * EXPIRE_UNITS.get(option.getUnit()) != seconds) {
            throw new InvalidArguments("linkExpireTimes 的 value 和 unit 必须同时提供且与 seconds 一致");
        }
    }

    private JsonNode readUpload() {
        return JsonUtil.toJsonNode(adminConfigApplicationService.getUploadConfig());
    }

    private void patchUpload(ObjectNode fields) {
        UpdateUploadSettingRequest request = requestBinding.read(fields, UpdateUploadSettingRequest.class, "fields");
        requestBinding.validateProperties(request, fields.propertyNames(), "fields");
        adminConfigApplicationService.updateUploadSetting(request);
    }

    private static HttpServletRequest currentHttpRequest() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes
                ? attributes.getRequest() : null;
    }

}