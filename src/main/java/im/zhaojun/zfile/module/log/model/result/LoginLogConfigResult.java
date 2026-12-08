package im.zhaojun.zfile.module.log.model.result;

import im.zhaojun.zfile.module.user.model.enums.LoginLogModeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "登录日志配置响应")
public class LoginLogConfigResult {

    @Schema(title = "登录日志记录模式", example = "ignoreAllPwd")
    private LoginLogModeEnum loginLogMode;

}