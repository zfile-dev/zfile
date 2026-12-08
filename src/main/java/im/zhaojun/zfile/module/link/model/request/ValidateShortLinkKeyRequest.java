package im.zhaojun.zfile.module.link.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
@Schema(description = "校验自定义短链 key 请求参数")
public class ValidateShortLinkKeyRequest {

    @NotBlank(message = "自定义短链 key 不能为空")
    private String customKey;

}