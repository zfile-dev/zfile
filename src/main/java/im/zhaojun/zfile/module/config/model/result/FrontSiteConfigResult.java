package im.zhaojun.zfile.module.config.model.result;

import im.zhaojun.zfile.module.config.model.enums.HeaderLayoutEnum;
import im.zhaojun.zfile.module.config.model.dto.LinkExpireDTO;
import im.zhaojun.zfile.module.config.model.enums.FileActionModeEnum;
import im.zhaojun.zfile.module.config.model.enums.FileClickModeEnum;
import im.zhaojun.zfile.module.config.model.enums.GuestHomepageScopeEnum;
import im.zhaojun.zfile.module.config.model.enums.RootViewModeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

/**
 * 全局站点设置响应类
 *
 * @author zhaojun
 */
@Data
@Schema(title="全局站点设置响应类")
public class FrontSiteConfigResult {

    private Boolean passwordLoginEnable;

    @Schema(title = "演示站模式")
    private boolean demoSite;

    @Schema(title = "是否已初始化", example = "true")
    private Boolean installed;

    @Schema(title = "直链地址前缀", example = "true", description ="直链地址前缀, 如 http(s)://ip:port/${直链前缀}/path/filename")
    private String directLinkPrefix;

    @Schema(title = "站点名称", example = "ZFile Site Name")
    private String siteName;

    @Schema(title = "备案号", example = "冀ICP备12345678号-1")
    private String icp;

    @Schema(title = "备案跳转地址", example = "https://beian.miit.gov.cn")
    private String icpLink;

    @Schema(title = "登录页是否显示备案号", example = "true")
    private Boolean loginShowIcp;

    @Schema(title = "页面布局", description ="full:全屏,center:居中", example = "full", requiredMode = Schema.RequiredMode.REQUIRED)
    private String layout;

    @Schema(title = "移动端页面布局", description ="full:全屏,center:居中", example = "full")
    private String mobileLayout;

    @Schema(title = "是否启用文件收藏功能", description = "全局开关，关闭后前台隐藏收藏入口，后端拒绝新增/取消收藏", example = "true")
    private Boolean favoriteEnabled;

    @Schema(title = "列表尺寸", description ="large:大,default:中,small:小", example = "default", requiredMode = Schema.RequiredMode.REQUIRED)
    private String tableSize;

    @Schema(title = "是否显示生成短链功能", example = "true", requiredMode = Schema.RequiredMode.REQUIRED)
    private Boolean showShortLink;

    @Schema(title = "是否显示生成路径链接功能", example = "true", requiredMode = Schema.RequiredMode.REQUIRED)
    private Boolean showPathLink;

    @Schema(title = "是否显示网站公告", example = "true", requiredMode = Schema.RequiredMode.REQUIRED)
    private Boolean showAnnouncement;

    @Schema(title = "网站公告", example = "ZFile 网站公告")
    private String announcement;

    @Schema(title = "自定义 JS")
    private String customJs;

    @Schema(title = "自定义 CSS")
    private String customCss;

    @Schema(title = "登录页自定义 CSS")
    private String loginCustomCss;

    @Schema(title = "登录页自定义 JS")
    private String loginCustomJs;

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

    @Schema(title = "首页视图模式", description = "all: 展示全部存储源, first: 自动打开首个存储源, mixed: 仅有一个可用存储源时自动打开，否则展示全部存储源", example = "mixed")
    private RootViewModeEnum rootViewMode;

    @Schema(title = "启用前台目录树", example = "true")
    private Boolean fileTreeEnabled;

    @Schema(title = "强制后端地址", description ="强制指定生成直链，短链，获取回调地址时的地址。", example = "http://xxx.example.com")
    private String forceBackendAddress;

    @Schema(title = "前端域名", description ="前端域名，前后端分离情况下需要配置.", example = "http://xxx.example.com")
    private String frontDomain;

    @Schema(title = "是否在前台显示登录按钮", example = "true")
    private Boolean showLogin;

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

    @Schema(title = "站点 Home Logo", example = "true")
    private String siteHomeLogo;

    @Schema(title = "站点 Logo 点击后链接", example = "https://www.zfile.vip")
    private String siteHomeLogoLink;

    @Schema(title = "站点 Logo 链接打开方式", example = "_blank")
    private String siteHomeLogoTargetMode;

    @Schema(title = "前台页头布局", description = "dual：双层导航；single：单行导航", example = "dual")
    private HeaderLayoutEnum headerLayout;

    @Schema(title = "短链过期时间设置", example = LinkExpireDTO.OPTIONS_EXAMPLE)
    private List<LinkExpireDTO> linkExpireTimes;

    @Schema(title = "分享有效期可选项(分钟)", description = "-1 表示永久，-2 表示自定义日期，正数为分钟时长", example = "[-1, 10080, 43200, -2]")
    private List<Integer> shareExpireOptions;

    @Schema(title = "默认分享有效期(分钟)", example = "10080")
    private Integer shareExpireDefault;

    @Schema(title = "是否默认记住密码", example = "true")
    private Boolean defaultSavePwd;

    @Schema(title = "普通下载是否启用确认弹窗", example = "true")
    private Boolean enableNormalDownloadConfirm;

    @Schema(title = "打包下载是否启用确认弹窗", example = "true")
    private Boolean enablePackageDownloadConfirm;

    @Schema(title = "批量下载是否启用确认弹窗", example = "true")
    private Boolean enableBatchDownloadConfirm;

    @Schema(title = "是否是游客", example = "true")
    private boolean guest;

    @Schema(title = "访客首页策略作用范围", example = "fileHome")
    private GuestHomepageScopeEnum guestHomepageScope;

    @Schema(title = "tus 上传端点（相对路径）", example = "/api/tus/upload")
    private String tusUploadUri;

    @Schema(title = "tus 上传分片大小（字节）", example = "5242880")
    private Integer tusChunkSize;

    @Schema(title = "OneDrive 上传分片大小（字节）", example = "10485760")
    private Integer onedriveChunkSize;

    @Schema(title = "S3 上传分片大小（字节）", example = "5242880")
    private Integer s3ChunkSize;

    @Schema(title = "又拍云上传分片大小（字节）", example = "5242880")
    private Integer upyunChunkSize;

    @Schema(title = "上传忽略文件规则", example = ".DS_Store\nThumbs.db")
    private String uploadIgnorePatterns;

    @Schema(title = "密码最低强度", description = "1=较弱,2=中等,3=较强", example = "3")
    private Integer passwordMinStrength;

    @Schema(title = "密码过期天数", description = "0 表示不限制", example = "0")
    private Integer passwordExpireDays;

    @Schema(title = "密码历史不可重复次数", description = "0 表示不校验", example = "3")
    private Integer passwordHistoryCount;

    @Schema(title = "密码最少位数", description = "默认 8", example = "8")
    private Integer passwordMinLength;

    @Schema(title = "允许的最大用户数", description = "免费版与开源版为 5，Pro 版与 Max 版为 null（不限制）", example = "5")
    private Integer licenseMaxUsers;

    @Schema(title = "允许的最大存储源数", description = "免费版与开源版为 8，Pro 版与 Max 版为 null（不限制）", example = "8")
    private Integer licenseMaxStorages;

    @Schema(title = "仪表盘区块排序", description = "管理后台仪表盘各区块的显示顺序（全局共享一套）", example = "[\"kpi\",\"monitor\",\"security\",\"download\",\"mounts\",\"build\",\"dns\"]")
    private List<String> dashboardSectionOrder;

    @Schema(title = "监控图平滑(EWMA)开关", description = "是否对监控趋势图曲线启用指数加权移动平均(EWMA)平滑", example = "true")
    private Boolean monitorEwmaEnabled;

}