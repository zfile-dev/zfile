package im.zhaojun.zfile.module.user.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "会话配置结果类")
public class SessionConfigResult implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(title = "会话有效期可选项(分钟)", description = "0表示仅本次，-1表示永不过期")
    private List<Integer> expireOptions;

    @Schema(title = "默认会话有效期(分钟)", description = "0表示仅本次，-1表示永不过期")
    private Integer expireDefault;

}