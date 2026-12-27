package im.zhaojun.zfile.module.config.model.request;

import im.zhaojun.zfile.module.config.model.enums.FileActionModeEnum;
import im.zhaojun.zfile.module.config.model.enums.FileClickModeEnum;
import im.zhaojun.zfile.module.config.model.enums.RootViewModeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "显示设置，只更新提交的字段")
public class UpdateViewSettingRequest {

    @Schema(title = "首页视图模式", description = "all: 展示全部存储源, first: 自动打开首个存储源, mixed: 仅有一个可用存储源时自动打开，否则展示全部存储源", example = "mixed")
    private RootViewModeEnum rootViewMode;

    @Schema(title = "启用前台目录树", example = "true")
    private Boolean fileTreeEnabled;

    @Schema(title = "启用文件收藏", example = "true")
    private Boolean favoriteEnabled;

    @Schema(title = "页面布局", description ="full:全屏,center:居中", example = "full")
    private String layout;

    @Schema(title = "移动端页面布局", description ="full:全屏,center:居中", example = "full")
    private String mobileLayout;

    @Schema(title = "列表尺寸", description ="large:大,default:中,small:小", example = "default")
    private String tableSize;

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
    @Size(max = 60 * 1024, message = "图标配置不能超过 60 KB")
    private String fileIconConfig;

    @Schema(title = "是否显示网站公告", example = "true")
    private Boolean showAnnouncement;

    @Schema(title = "网站公告", example = "ZFile 网站公告")
    private String announcement;

    @Schema(title = "自定义 CSS")
    private String customCss;

    @Schema(title = "自定义 JS")
    private String customJs;

    @Schema(title = "登录页自定义 CSS")
    private String loginCustomCss;

    @Schema(title = "登录页自定义 JS")
    private String loginCustomJs;

    @Schema(title = "管理后台自定义 CSS")
    private String adminCustomCss;

    @Schema(title = "管理后台自定义 JS")
    private String adminCustomJs;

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
    @Pattern(regexp = "(?s).*\\S.*", message = "kkFileView 水印模板不能为空白")
    private String kkFileViewWatermarkText;

    @Schema(title = "默认最大显示文件数", example = "1000")
    @Min(value = 1, message = "显示文件数量至少为 1")
    private Integer maxShowSize;

    @Schema(title = "每次加载更多文件数", example = "50")
    @Min(value = 1, message = "显示文件数量至少为 1")
    private Integer loadMoreSize;

    @Schema(title = "滚动到底部自动加载", example = "false")
    private Boolean autoLoadMore;

    @Schema(title = "默认排序字段", example = "name")
    private String defaultSortField;

    @Schema(title = "默认排序方向", example = "asc")
    private String defaultSortOrder;

    @Schema(title = "文件夹始终排在文件前面", example = "true")
    private Boolean folderFirst;

    @Schema(title = "是否默认记住密码", example = "true")
    private Boolean defaultSavePwd;

    @Schema(title = "是否显示密码文件夹锁图标", example = "true")
    private Boolean showFolderPasswordBadge;

    @Schema(title = "普通下载是否启用确认弹窗", example = "true")
    private Boolean enableNormalDownloadConfirm;

    @Schema(title = "打包下载是否启用确认弹窗", example = "true")
    private Boolean enablePackageDownloadConfirm;

    @Schema(title = "批量下载是否启用确认弹窗", example = "true")
    private Boolean enableBatchDownloadConfirm;

}