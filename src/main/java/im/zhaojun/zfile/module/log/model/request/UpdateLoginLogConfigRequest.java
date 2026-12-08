package im.zhaojun.zfile.module.log.model.request;

import im.zhaojun.zfile.module.user.model.enums.LoginLogModeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "登录日志配置更新请求")
public class UpdateLoginLogConfigRequest {

    @Schema(title = "登录日志记录模式", example = "ignoreAllPwd")
    @NotNull(message = "登录日志记录模式不能为空")
    private LoginLogModeEnum loginLogMode;

}