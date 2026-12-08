package im.zhaojun.zfile.module.user.model.result;

import lombok.Data;

import java.io.Serializable;

@Data
public class LoginResult implements Serializable {

    private static final long serialVersionUID = 1L;

    private String token;

    private boolean admin;

    private String adminLoginRedirect;

    private boolean passwordExpired;

    public LoginResult(String tokenValue, boolean isAdmin) {
        this.token = tokenValue;
        this.admin = isAdmin;
    }

    public LoginResult(String tokenValue, boolean isAdmin, String adminLoginRedirect) {
        this.token = tokenValue;
        this.admin = isAdmin;
        this.adminLoginRedirect = adminLoginRedirect;
    }

}