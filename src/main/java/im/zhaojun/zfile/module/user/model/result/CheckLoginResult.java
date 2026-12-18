package im.zhaojun.zfile.module.user.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;

@Data
public class CheckLoginResult implements Serializable {

    private String loginPolicy;

    private static final long serialVersionUID = 1L;

    private Boolean isLogin;

    private Boolean isAdmin;

    private String username;

    private String nickname;

    private Boolean passwordExpired;

    @Schema(title = "管理员登录后跳转地址", description = "仅已登录管理员返回")
    private String adminLoginRedirect;

}