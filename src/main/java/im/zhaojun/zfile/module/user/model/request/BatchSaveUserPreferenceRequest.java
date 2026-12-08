package im.zhaojun.zfile.module.user.model.request;

import tools.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.Map;

/**
 * 批量保存用户个人偏好请求。
 *
 * @author zhaojun
 */
@Data
public class BatchSaveUserPreferenceRequest {

    @NotEmpty(message = "偏好项不能为空")
    @Schema(title = "偏好项")
    private Map<String, JsonNode> preferences;

}