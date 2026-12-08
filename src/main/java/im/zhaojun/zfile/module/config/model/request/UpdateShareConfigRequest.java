package im.zhaojun.zfile.module.config.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "分享设置请求参数类")
public class UpdateShareConfigRequest {

    @Schema(title = "分享有效期可选项(分钟)", description = "-1 表示永久，-2 表示自定义日期，正数为分钟时长", example = "[-1, 10080, 43200, -2]")
    @NotEmpty(message = "分享有效期可选项不能为空")
    private List<@NotNull(message = "分享有效期可选项不能为空")
            @Min(value = -2, message = "分享有效期仅允许 -2(自定义)、-1(永久) 或正整数分钟") Integer> shareExpireOptions;

    @Schema(title = "默认分享有效期(分钟)", description = "-1 表示永久，正数为分钟时长", example = "10080")
    @NotNull(message = "默认分享有效期不能为空")
    private Integer shareExpireDefault;

    @Schema(title = "分享允许匿名访问", description = "关闭后未登录访客需先登录才能查看分享；不传时保持原值", example = "true")
    private Boolean shareAllowAnonymous;

}