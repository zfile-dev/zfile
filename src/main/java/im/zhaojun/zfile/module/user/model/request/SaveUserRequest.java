package im.zhaojun.zfile.module.user.model.request;

import com.fasterxml.jackson.annotation.JsonIgnore;
import im.zhaojun.zfile.module.user.model.entity.UserStorageSource;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;
import java.util.Set;

@Data
public class SaveUserRequest {

    @JsonIgnore
    private boolean mergeStoragePermissions;

    private String loginPolicy;

    @Schema(title="用户 id")
    private Integer id;

    @Schema(title="用户名")
    private String username;

    @Schema(title="昵称")
    private String nickname;

    @Schema(title="邮箱")
    private String email;

    @Schema(title="邮箱是否已验证")
    private Boolean emailVerified;

    @Schema(title="密码", description="新增时跟随系统且全站开启密码登录，或自定义方式包含密码登录时必填。编辑时留空保留原密码。")
    private String password;

    @Schema(title="用户默认权限", description ="当新增存储源时, 自动授予该用户新存储源的权限.")
    private Set<String> defaultPermissions;

    @Schema(title="授予给用户的存储策略列表")
    private List<UserStorageSource> userStorageSourceList;

    @Schema(title="是否启用")
    private Boolean enable;

    @Schema(title = "管理员登录后跳转地址", example = "/admin/storage")
    private String adminLoginRedirect;

}