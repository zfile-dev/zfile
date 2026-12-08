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
@Schema(description = "会话设置请求参数类")
public class UpdateSessionConfigRequest {

    // 小于 -1 的时长换算后为负数，Sa-Token 不会持久化这类 token，登录后会立即失效。
    @Schema(title = "会话有效期可选项(分钟)", description = "0 表示仅本次，-1 表示永不过期", example = "[0, 60, 1440, 10080, 43200, -1]")
    @NotEmpty(message = "会话有效期可选项不能为空")
    private List<@NotNull(message = "会话有效期可选项不能为空")
            @Min(value = -1, message = "会话有效期仅允许 -1、0 或正整数") Integer> sessionExpireOptions;

    @Schema(title = "默认会话有效期(分钟)", description = "0 表示仅本次，-1 表示永不过期", example = "10080")
    @NotNull(message = "默认会话有效期不能为空")
    private Integer sessionExpireDefault;

}