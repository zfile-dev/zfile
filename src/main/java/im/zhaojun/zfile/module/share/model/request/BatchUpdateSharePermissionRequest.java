package im.zhaojun.zfile.module.share.model.request;

import im.zhaojun.zfile.module.share.model.dto.SharePermissionDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "批量更新分享权限请求")
public class BatchUpdateSharePermissionRequest {

    @Schema(title = "分享 key 集合", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotEmpty(message = "分享 key 不能为空")
    private List<@NotBlank(message = "分享 key 不能为空") String> shareKeys;

    @Schema(title = "分享权限", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "分享权限不能为空")
    @Valid
    private SharePermissionDTO permission;

}