package im.zhaojun.zfile.module.config.model.request;

import im.zhaojun.zfile.module.config.model.enums.GuestHomepageModeEnum;
import im.zhaojun.zfile.module.config.model.enums.GuestHomepageScopeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "访客首页设置请求参数类")
public class UpdateGuestConfigRequest {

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
    @Size(max = 20000, message = "访客首页自定义 HTML 长度不能超过 20000 个字符")
    private String guestIndexHtml;

}