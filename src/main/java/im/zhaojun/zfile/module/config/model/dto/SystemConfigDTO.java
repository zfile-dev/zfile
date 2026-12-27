package im.zhaojun.zfile.module.config.model.dto;

import im.zhaojun.zfile.module.config.model.enums.HeaderLayoutEnum;
import im.zhaojun.zfile.module.config.annotation.JSONStringParse;
import im.zhaojun.zfile.module.config.model.enums.FileActionModeEnum;
import im.zhaojun.zfile.module.config.model.enums.FileClickModeEnum;
import im.zhaojun.zfile.module.config.model.enums.GuestHomepageModeEnum;
import im.zhaojun.zfile.module.config.model.enums.GuestHomepageScopeEnum;
import im.zhaojun.zfile.module.config.model.enums.RootViewModeEnum;
import im.zhaojun.zfile.module.dns.enums.DnsModeEnum;
import im.zhaojun.zfile.module.dns.result.DnsCheckResult;
import im.zhaojun.zfile.module.link.model.enums.RefererTypeEnum;
import im.zhaojun.zfile.module.user.model.enums.LoginCaptchaModeEnum;
import im.zhaojun.zfile.module.user.model.enums.LoginLogModeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 系统设置传输类
 *
 * @author zhaojun
 */
@Data
@Schema(description = "系统设置类")
// 配置加载器直接读写字段，MCP 还通过 Jackson 和 Spring Bean 属性访问配置。
public class SystemConfigDTO implements Serializable {

    private Boolean passwordLoginEnable;

    private static final long serialVersionUID = 1L;

    @JSONStringParse
    @Schema(title = "MCP 个人密钥策略")
    private im.zhaojun.zfile.module.mcp.McpAccessPolicy mcpAccessPolicy;

    @Schema(title = "启用 MCP 服务")
    private Boolean mcpEnabled;

    @JSONStringParse
    @Schema(title = "MCP 已启用的功能分档")
    private List<String> mcpScopes;

    @Schema(title = "站点名称", example = "ZFile Site Name")
    private String siteName;

    @Schema(title = "备案号", example = "冀ICP备12345678号-1")
    private String icp;

    @Schema(title = "备案跳转地址", example = "https://beian.miit.gov.cn")
    private String icpLink;

    @Schema(title = "登录页是否显示备案号", example = "true")
    private Boolean loginShowIcp;

    @Schema(title = "自定义 JS")
    private String customJs;

    @Schema(title = "自定义 CSS")
    private String customCss;

    @Schema(title = "登录页自定义 CSS")
    private String loginCustomCss;

    @Schema(title = "登录页自定义 JS")
    private String loginCustomJs;

    @Schema(title = "管理后台自定义 CSS")
    private String adminCustomCss;

    @Schema(title = "管理后台自定义 JS")
    private String adminCustomJs;

    @Schema(title = "列表尺寸", description ="large:大,default:中,small:小", example = "default")
    private String tableSize;

    @Schema(title = "网络代理连通性测试目标地址", example = "https://www.google.com/generate_204")
    private String proxyTestTargetUrl;

    @Schema(title = "网络代理连通性测试连接超时秒数", example = "5")
    private Integer proxyTestConnectTimeoutSecond;

    @Schema(title = "网络代理连通性测试响应超时秒数", example = "10")
    private Integer proxyTestReadTimeoutSecond;

    @Schema(title = "网站公告", example = "ZFile 网站公告")
    private String announcement;

    @Schema(title = "是否显示网站公告", example = "true")
    private Boolean showAnnouncement;

    @Schema(title = "页面布局", description ="full:全屏,center:居中", example = "full")
    private String layout;

    @Schema(title = "移动端页面布局", description ="full:全屏,center:居中", example = "full")
    private String mobileLayout;

    @Schema(title = "是否启用文件收藏功能", description = "全局开关，关闭后隐藏收藏入口并拒绝新增/取消收藏", example = "true")
    private Boolean favoriteEnabled;

    @Schema(title = "是否显示生成短链功能", example = "true")
    private Boolean showShortLink;

    @Schema(title = "是否显示生成路径链接功能", example = "true")
    private Boolean showPathLink;

    @Schema(title = "是否已初始化", example = "true")
    private Boolean installed;

    @Schema(title = "新特性引导起始版本")
    private String releaseGuideBaseline;

    @Schema(title = "自定义视频文件后缀格式")
    private String customVideoSuffix;

    @Schema(title = "自定义图像文件后缀格式")
    private String customImageSuffix;

    @Schema(title = "自定义音频文件后缀格式")
    private String customAudioSuffix;

    @Schema(title = "自定义文本文件后缀格式")
    private String customTextSuffix;

    @Schema(title = "自定义Office后缀格式")
    private String customOfficeSuffix;

    @Schema(title = "自定义kkFileView后缀格式")
    private String customKkFileViewSuffix;

    @Schema(title = "预览器优先级配置",
            description = "JSON 字符串：key 为预览器类型，value 为优先级（数字越小优先级越高）",
            example = "{\"video\":0,\"audio\":0,\"image\":0,\"pdf\":0,\"text\":1,\"office\":2,\"three3d\":3,\"kkfileview\":4}")
    private String previewerPriority;

    @Schema(title = "文件图标覆盖规则（JSON）")
    private String fileIconConfig;

    @Schema(title = "直链地址前缀")
    private String directLinkPrefix;

    @Schema(title = "直链 Referer 防盗链类型")
    private RefererTypeEnum refererType;

    @Schema(title = "是否记录直链下载日志", example = "true")
    private Boolean recordDirectLinkDownloadLog;

    @Schema(title = "是否记录短链下载日志", example = "true")
    private Boolean recordShortLinkDownloadLog;

    @Schema(title = "是否记录代理下载日志", example = "true")
    private Boolean recordProxyDownloadLog;

    @Schema(title = "是否记录前端下载日志（文件列表、分享页下载）", example = "true")
    private Boolean recordFrontendDownloadLog;

    @Schema(title = "是否记录预览日志", example = "false")
    private Boolean recordPreviewLog;

    @Schema(title = "是否允许在线预览可执行内容（HTML/SVG 等）", description = "开启后此类文件会在本站域名下直接渲染，上传者可借此实施 XSS 攻击，建议仅在全部上传者均可信时开启", example = "false")
    private Boolean allowActiveContentPreview;

    @Schema(title = "直链 Referer 是否允许为空")
    private Boolean refererAllowEmpty;

    @Schema(title = "直链 Referer 值")
    private String refererValue;

    @Schema(title = "是否启用登录 Turnstile 校验", example = "false")
    private Boolean loginTurnstileEnable;

    @Schema(title = "登录 Turnstile Site Key")
    private String loginTurnstileSiteKey;

    @Schema(title = "登录 Turnstile Secret Key")
    private String loginTurnstileSecretKey;

    @Schema(title = "首页视图模式", description = "all: 展示全部存储源, first: 自动打开首个存储源, mixed: 仅有一个可用存储源时自动打开，否则展示全部存储源", example = "mixed")
    private RootViewModeEnum rootViewMode;

    @Schema(title = "启用前台目录树", example = "true")
    private Boolean fileTreeEnabled;

    @Schema(title = "强制后端地址", description ="强制指定生成直链，短链，获取回调地址时的地址。", example = "http://xxx.example.com")
    private String forceBackendAddress;

    @Schema(title = "前端域名", description ="前端域名，前后端分离情况下需要配置.", example = "http://xxx.example.com")
    private String frontDomain;

    @Schema(title = "DNS 模式", description = "system/custom", example = "system")
    private DnsModeEnum dnsMode;

    @Schema(title = "自定义 DNS 地址", example = "223.5.5.5")
    private String customDnsServer;

    @JSONStringParse
    @Schema(title = "最近一次 DNS 检测详情")
    private DnsCheckResult dnsLastCheckDetails;

    @Schema(title = "是否关闭 DNS 登录提醒", description = "true 关闭登录后 DNS 异常弹窗，检测与状态仍保留", example = "false")
    private Boolean dnsLoginNotifyDisabled;

    @Schema(title = "是否在前台显示登录按钮", example = "true")
    private Boolean showLogin;

    @Schema(title = "是否启用 Passkey 登录", example = "false")
    private Boolean passkeyEnable;

    @Schema(title = "登录页是否自动启用 Passkey", description = "仅对支持 Conditional UI 的浏览器生效", example = "false")
    private Boolean passkeyAutoLogin;

    @Schema(title = "是否启用双因素认证功能", example = "true")
    private Boolean twoFactorEnable;

    @Schema(title = "安全登录入口", description = "用于隐藏默认登录地址的安全入口，不包含 '/'", example = "admin")
    private String secureLoginEntry;

    @Schema(title = "登录日志模式", example = "all")
    private LoginLogModeEnum loginLogMode;

    @Schema(title = "AES 密钥 (Hex)", example = "3f9c2a7d41b85e06c1d4f8a92b7e6035")
    private String rsaHexKey;

    @Schema(title = "使用独立预览页打开文件", example = "false")
    private Boolean standalonePreview;

    @Schema(title = "默认文件点击习惯", example = "click")
    private FileClickModeEnum fileClickMode;

    @Schema(title = "移动端默认文件点击习惯", example = "click")
    private FileClickModeEnum mobileFileClickMode;

    @Schema(title = "默认文件夹点击习惯", example = "click")
    private FileClickModeEnum folderClickMode;

    @Schema(title = "移动端默认文件夹点击习惯", example = "click")
    private FileClickModeEnum mobileFolderClickMode;

    @Schema(title = "PC 端操作菜单模式", example = "context")
    private FileActionModeEnum actionMode;

    @Schema(title = "移动端操作菜单模式", example = "both")
    private FileActionModeEnum mobileActionMode;

    @Schema(title = "最大同时上传文件数", example = "5")
    private Integer maxFileUploads;

    @Schema(title = "onlyOffice 在线预览地址", example = "http://office.zfile.vip")
    private String onlyOfficeUrl;

    @Schema(title = "OnlyOffice 安全回调地址", description = "OnlyOffice 访问 ZFile 的基础地址，留空沿用后端地址")
    private String onlyOfficeCallbackBaseUrl;

    @Schema(title = "onlyOffice Secret", example = "YOUR_ONLY_OFFICE_SECRET")
    private String onlyOfficeSecret;

    @Schema(title = "kkFileView 在线预览地址", example = "http://kkfile.zfile.vip")
    private String kkFileViewUrl;

    @Schema(title = "kkFileView 预览方式", example = "iframe/newTab")
    private String kkFileViewOpenMode;

    @Schema(title = "kkFileView 弹窗显示新标签按钮", example = "true")
    private Boolean kkFileViewShowNewTabButton;

    @Schema(title = "kkFileView 实例访问密钥")
    private String kkFileViewAccessKey;

    @Schema(title = "启用 kkFileView 动态水印")
    private Boolean kkFileViewWatermarkEnabled;

    @Schema(title = "kkFileView 水印模板，支持 {siteName}、{username}、{time}")
    private String kkFileViewWatermarkText;

    @Schema(title = "默认最大显示文件数", example = "1000")
    private Integer maxShowSize;

    @Schema(title = "每次加载更多文件数", example = "50")
    private Integer loadMoreSize;

    @Schema(title = "滚动到底部自动加载", example = "false")
    private Boolean autoLoadMore;

    @Schema(title = "默认排序字段", example = "name")
    private String defaultSortField;

    @Schema(title = "默认排序方向", example = "asc")
    private String defaultSortOrder;

    @Schema(title = "文件夹始终排在文件前面", example = "true")
    private Boolean folderFirst;

    @Schema(title = "站点 Home 名称", example = "xxx 的小站")
    private String siteHomeName;

    @Schema(title = "站点 Home Logo", example = "https://www.zfile.vip/logo.png")
    private String siteHomeLogo;

    @Schema(title = "站点 Logo 点击后链接", example = "https://www.zfile.vip")
    private String siteHomeLogoLink;

    @Schema(title = "站点 Logo 链接打开方式", example = "_blank")
    private String siteHomeLogoTargetMode;

    @Schema(title = "前台页头布局", description = "dual：双层导航；single：单行导航", example = "dual")
    private HeaderLayoutEnum headerLayout;

    @Schema(title = "管理员页面点击 Logo 回到首页打开方式", example = "_blank")
    private String siteAdminLogoTargetMode;

    @Schema(title = "管理员页面点击版本号打开更新日志", example = "true")
    private Boolean siteAdminVersionOpenChangeLog;

    @Schema(title = "单 IP 请求统计窗口（秒）", example = "60")
    private Integer linkLimitSecond;

    @Schema(title = "单 IP 请求上限（直链和短链合计）", example = "10")
    private Integer linkDownloadLimit;

    @Schema(title = "网站 favicon 图标地址", example = "https://www.example.com/favicon.ico")
    private String faviconUrl;

    @Schema(title = "短链过期时间设置", example = LinkExpireDTO.OPTIONS_EXAMPLE)
    @JSONStringParse
    private List<LinkExpireDTO> linkExpireTimes;

    @Schema(title = "是否默认记住密码", example = "true")
    private Boolean defaultSavePwd;

    @Schema(title = "是否显示密码文件夹锁图标", description = "关闭后文件列表不再展示密码文件夹的锁图标（不影响进入文件夹时的密码校验）", example = "true")
    private Boolean showFolderPasswordBadge;

    @Schema(title = "普通下载是否启用确认弹窗", example = "true")
    private Boolean enableNormalDownloadConfirm;

    @Schema(title = "打包下载是否启用确认弹窗", example = "true")
    private Boolean enablePackageDownloadConfirm;

    @Schema(title = "批量下载是否启用确认弹窗", example = "true")
    private Boolean enableBatchDownloadConfirm;

    @Schema(title = "访问 ip 黑名单", example = "162.13.1.0/24\n192.168.1.1")
    private String accessIpBlocklist;

    @Schema(title = "访问 ua 黑名单", example = "Mozilla/5.0 (Linux; Android) AppleWebKit/537.36*")
    private String accessUaBlocklist;

    @Schema(title = "登录图片验证码模式", example = "afterFailures")
    private LoginCaptchaModeEnum loginCaptchaMode;

    @Schema(title = "登录图片验证码失败次数阈值", example = "3")
    private Integer loginCaptchaFailThreshold;

    @Schema(title = "登录图片验证码重置窗口（分钟）", example = "10")
    private Integer loginCaptchaResetWindowMinutes;

    @Schema(title = "是否启用 IP 登录锁定", example = "false")
    private Boolean loginIpLockEnabled;

    @Schema(title = "IP 登录失败次数阈值", example = "5")
    private Integer loginIpFailThreshold;

    @Schema(title = "IP 登录失败统计窗口（分钟）", example = "10")
    private Integer loginIpFailWindowMinutes;

    @Schema(title = "IP 登录锁定时长（分钟）", example = "15")
    private Integer loginIpLockMinutes;

    @Schema(title = "密码最低强度", description = "1=较弱,2=中等,3=较强；新密码必须达到该档位", example = "3")
    private Integer passwordMinStrength;

    @Schema(title = "密码过期天数", description = "0 表示不限制；超过该天数未改密则登录时强制改密", example = "0")
    private Integer passwordExpireDays;

    @Schema(title = "密码历史不可重复次数", description = "0 表示不校验；新密码不能与最近 N 次（含当前）相同", example = "3")
    private Integer passwordHistoryCount;

    @Schema(title = "密码最少位数", description = "新密码最少长度，默认 8", example = "8")
    private Integer passwordMinLength;

    @Schema(title = "修改密码后注销其他会话", description = "为 true 时，用户或管理员修改密码后注销该用户的登录会话，修改者本人当前会话保留", example = "true")
    private Boolean passwordChangeLogoutSessions;

    @Schema(title = "访客首页模式", example = "customHtml")
    private GuestHomepageModeEnum guestHomepageMode;

    @Schema(title = "访客首页策略作用范围", example = "fileHome")
    private GuestHomepageScopeEnum guestHomepageScope;

    @Schema(title = "访客首页标题")
    private String guestHomepageTitle;

    @Schema(title = "访客首页文本内容")
    private String guestHomepageMessage;

    @Schema(title = "访客首页是否显示登录按钮", example = "true")
    private Boolean guestHomepageShowLoginButton;

    @Schema(title = "访客首页显示内容")
    private String guestIndexHtml;

    @Schema(title = "tus 上传缓存存储路径", example = "/tmp/tus")
    private String tusStoragePath;

    @Schema(title = "tus 上传会话过期时间（毫秒）", example = "86400000")
    private Long tusUploadExpiration;

    @Schema(title = "tus 上传分片大小（字节）", example = "5242880")
    private Integer tusChunkSize;

    @Schema(title = "tus 单文件最大上传大小（字节）", example = "10737418240")
    private Long tusMaxUploadSize;

    @Schema(title = "会话有效期可选项(分钟)", description = "0表示仅本次，-1表示永不过期", example = "[0, 60, 1440, 10080, 43200, -1]")
    @JSONStringParse
    private List<Integer> sessionExpireOptions;

    @Schema(title = "默认会话有效期(分钟)", description = "0表示仅本次，-1表示永不过期", example = "10080")
    private Integer sessionExpireDefault;

    @Schema(title = "分享有效期可选项(分钟)", description = "-1 表示永久，-2 表示自定义日期，正数为分钟时长", example = "[-1, 10080, 43200, -2]")
    @JSONStringParse
    private List<Integer> shareExpireOptions;

    @Schema(title = "默认分享有效期(分钟)", description = "-1 表示永久，正数为分钟时长", example = "10080")
    private Integer shareExpireDefault;

    @Schema(title = "分享允许匿名访问", description = "关闭后未登录访客需先登录才能查看分享", example = "true")
    private Boolean shareAllowAnonymous;

    @Schema(title = "管理员登录后跳转地址", description = "管理员登录后默认跳转的地址，优先级高于 URL 参数中的 redirect", example = "/admin/storage")
    private String adminLoginRedirect;

    @Schema(title = "OneDrive 上传分片大小（字节）", example = "10485760")
    private Integer onedriveChunkSize;

    @Schema(title = "S3 上传分片大小（字节）", example = "5242880")
    private Integer s3ChunkSize;

    @Schema(title = "又拍云上传分片大小（字节）", example = "5242880")
    private Integer upyunChunkSize;

    @Schema(title = "上传忽略文件规则", description = "多个规则用换行分隔，支持 * 通配符，匹配文件名", example = ".DS_Store\nThumbs.db\ndesktop.ini\n._*")
    private String uploadIgnorePatterns;

    @Schema(title = "自定义客户端真实 IP 请求头",
            description = "用于在 CDN/反向代理场景下识别客户端真实 IP 的请求头列表，多个请求头用换行分隔，按顺序匹配。常见取值如 CF-Connecting-IP、EO-Connecting-IP、True-Client-IP 等。",
            example = "CF-Connecting-IP\nEO-Connecting-IP\nTrue-Client-IP")
    private String customClientIpHeaders;

    @Schema(title = "可信代理 IP/CIDR",
            description = "只有 TCP 对端地址命中这些规则时，才信任客户端真实 IP 请求头。多个规则用换行分隔。",
            example = "127.0.0.1/32\n10.0.0.0/8")
    private String trustedProxyCidrs;

    @Schema(title = "仪表盘区块排序", description = "管理后台仪表盘各区块的显示顺序（全局共享一套）", example = "[\"kpi\",\"monitor\",\"security\",\"mounts\",\"system\"]")
    @JSONStringParse
    private List<String> dashboardSectionOrder;

    @Schema(title = "监控图平滑(EWMA)开关", description = "是否对监控趋势图曲线启用指数加权移动平均(EWMA)平滑", example = "true")
    private Boolean monitorEwmaEnabled;

    @Schema(title = "是否允许用户自主注册", example = "false")
    private Boolean registrationEnabled;

    @Schema(title = "注册时是否必须验证邮箱", example = "false")
    private Boolean registrationEmailVerificationEnabled;

    @Schema(title = "注册时是否必须填写邀请码", example = "false")
    private Boolean registrationInviteRequired;

    @Schema(title = "注册时是否启用图片验证码", example = "false")
    private Boolean registrationImageCaptchaEnabled;

    @Schema(title = "注册时是否启用 Cloudflare Turnstile", example = "false")
    private Boolean registrationTurnstileEnabled;

    @Schema(title = "注册 Cloudflare Turnstile Site Key")
    private String registrationTurnstileSiteKey;

    @Schema(title = "注册 Cloudflare Turnstile Secret Key")
    private String registrationTurnstileSecretKey;

    @Schema(title = "邮箱验证码有效期（分钟）", example = "10")
    private Integer registrationEmailCodeExpireMinutes;

    @Schema(title = "邮箱验证码重发间隔（秒）", example = "60")
    private Integer registrationEmailCodeResendSeconds;

    @Schema(title = "是否允许用户通过邮箱找回密码", example = "false")
    private Boolean passwordResetEnabled;

    @Schema(title = "是否允许使用邮箱验证码登录", example = "false")
    private Boolean emailLoginEnabled;

}