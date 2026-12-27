package im.zhaojun.zfile.module.config.model.result;

import im.zhaojun.zfile.module.config.model.request.UpdateSiteSettingRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * @author zhaojun
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "站点设置响应参数类")
public class SiteConfigResult extends UpdateSiteSettingRequest {

    @Schema(title = "是否启用文件收藏功能", description = "全局开关，关闭后前台隐藏收藏入口，后端拒绝新增/取消收藏", example = "true")
    private Boolean favoriteEnabled;

    @Schema(title = "新特性引导起始版本", accessMode = Schema.AccessMode.READ_ONLY)
    private String releaseGuideBaseline;

}