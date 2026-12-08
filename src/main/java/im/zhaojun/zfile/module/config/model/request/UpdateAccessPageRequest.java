package im.zhaojun.zfile.module.config.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
@Schema(description = "访问控制整页保存请求")
public class UpdateAccessPageRequest {

    @Valid
    @NotNull
    private UpdateGuestConfigRequest guest;

    @Valid
    @NotNull
    private UpdateAccessSettingRequest access;

}