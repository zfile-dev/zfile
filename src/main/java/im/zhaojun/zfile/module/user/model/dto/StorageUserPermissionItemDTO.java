package im.zhaojun.zfile.module.user.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Set;

/**
 * 存储源视角下单个用户对该存储源的权限明细.
 *
 * @author zhaojun
 */
@Data
@Builder
@Schema(description = "存储源视角用户权限明细")
public class StorageUserPermissionItemDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(title = "用户 ID")
    private Integer userId;

    @Schema(title = "用户名")
    private String username;

    @Schema(title = "昵称")
    private String nickname;

    @Schema(title = "是否内置用户", description = "内置管理员 / 匿名用户, 前端可据此标记")
    private Boolean builtin;

    @Schema(title = "允许访问的基础路径")
    private String rootPath;

    @Schema(title = "是否启用")
    private Boolean enable;

    @Schema(title = "代理下载限速", description = "单位 KB/s, null 表示继承存储源配置, 0 表示不限速, 正数覆盖存储源默认值")
    private Integer proxyLimitSpeed;

    @Schema(title = "代理上传限速", description = "单位 KB/s, null 表示继承存储源配置, 0 表示不限速, 正数覆盖存储源默认值")
    private Integer proxyUploadLimitSpeed;

    @Schema(title = "权限列表")
    private Set<String> permissions;

}