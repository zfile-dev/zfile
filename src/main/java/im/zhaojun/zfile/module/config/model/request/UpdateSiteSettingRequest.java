package im.zhaojun.zfile.module.config.model.request;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import im.zhaojun.zfile.module.config.model.enums.HeaderLayoutEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "站点设置请求参数类")
public class UpdateSiteSettingRequest {

    @Schema(title = "站点名称", example = "ZFile Site Name")
    @JsonSetter(nulls = Nulls.FAIL)
    @Pattern(regexp = "(?s).*[^\\p{javaWhitespace}].*", message = "站点名称不能为空")
    private String siteName;

    @Schema(title = "强制后端地址", description ="强制指定生成直链，短链，获取回调地址时的地址。", example = "http://xxx.example.com")
    private String forceBackendAddress;

    @Schema(title = "前端域名", description ="前端域名，前后端分离情况下需要配置.", example = "http://xxx.example.com")
    private String frontDomain;

    @Schema(title = "备案号", example = "冀ICP备12345678号-1")
    private String icp;

    @Schema(title = "备案跳转地址", example = "https://beian.miit.gov.cn")
    private String icpLink;

    @Schema(title = "登录页是否显示备案号", example = "true")
    private Boolean loginShowIcp;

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

    @Schema(title = "网站 favicon 图标地址", example = "https://www.example.com/favicon.ico")
    private String faviconUrl;

    @Schema(title = "管理员页面点击 Logo 回到首页打开方式", example = "_blank")
    private String siteAdminLogoTargetMode;

    @Schema(title = "管理员页面点击版本号打开更新日志", example = "true")
    private Boolean siteAdminVersionOpenChangeLog;

}