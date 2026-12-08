package im.zhaojun.zfile.module.registration.model.result;

import im.zhaojun.zfile.module.user.model.result.UserRootDirectoryFailure;
import lombok.Data;

import java.util.List;

@Data
public class RegisterUserResult {

    private Integer userId;

    private String username;

    /**
     * 用户目录创建失败的存储源，注册事务提交后创建目录时填入。账号已创建，用户需联系管理员补建目录。
     */
    private List<UserRootDirectoryFailure> rootDirectoryFailures;

    public RegisterUserResult(Integer userId, String username) {
        this.userId = userId;
        this.username = username;
    }

}