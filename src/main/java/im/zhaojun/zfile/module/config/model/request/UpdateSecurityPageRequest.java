package im.zhaojun.zfile.module.config.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
@Schema(description = "登录安全整页保存请求")
public class UpdateSecurityPageRequest {

    @Valid
    @NotNull
    private UpdateSecuritySettingRequest security;

    @Valid
    @NotNull
    private UpdateSessionConfigRequest session;

}