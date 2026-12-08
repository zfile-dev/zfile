package im.zhaojun.zfile.module.permission.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.Set;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "新增 / 编辑权限模板请求")
public class SavePermissionTemplateRequest {

    @Schema(title = "模板 ID, 新增时为空, 编辑时必填")
    private Integer id;

    @Schema(title = "模板名称", example = "只读可下载")
    private String name;

    @Schema(title = "权限集合")
    private Set<String> permissions;

}