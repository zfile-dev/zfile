package im.zhaojun.zfile.module.user.model.response;

import im.zhaojun.zfile.module.sso.model.response.UserSsoProvider;
import im.zhaojun.zfile.module.user.model.dto.UserStorageSourceDetailDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

import java.util.Date;
import java.util.List;
import java.util.Set;

@Data
@Builder
public class UserDetailResponse {

    private String loginPolicy;

    private List<String> availableLoginMethods;

    private Integer id;

    private String username;

    private String nickname;

    private String email;

    private Boolean emailVerified;

    private String pendingEmail;

    private Set<String> defaultPermissions;

    private List<UserStorageSourceDetailDTO> userStorageSourceList;

    private Boolean enable;

    private Date createTime;

    private Boolean twoFaEnabled;

    private Integer passkeyCount;

    private Integer ssoBindingCount;

    private List<UserSsoProvider> ssoProviders;

    @Schema(title = "管理员登录后跳转地址", example = "/admin/storage")
    private String adminLoginRedirect;

}