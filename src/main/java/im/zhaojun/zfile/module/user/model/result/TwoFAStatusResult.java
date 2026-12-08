package im.zhaojun.zfile.module.user.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;

/**
 * 2FA 状态返回结果
 *
 * @author zhaojun
 */
@Data
@Schema(description = "2FA 状态结果")
public class TwoFAStatusResult implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(title = "是否已配置 2FA")
    private Boolean configured;

    @Schema(title = "是否已启用 2FA")
    private Boolean enabled;

}