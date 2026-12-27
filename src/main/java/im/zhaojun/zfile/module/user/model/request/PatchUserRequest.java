package im.zhaojun.zfile.module.user.model.request;

import im.zhaojun.zfile.module.user.model.entity.UserStorageSource;
import lombok.Data;

import java.util.List;
import java.util.Set;

/**
 * 普通用户局部更新补丁。省略的字段保留原值，默认只合并提交的存储源授权。
 */
@Data
public class PatchUserRequest {

    private String username;

    private String nickname;

    private String email;

    private Boolean emailVerified;

    private String password;

    private String loginPolicy;

    private Boolean enable;

    private Set<String> defaultPermissions;

    private List<UserStorageSource> userStorageSourceList;

    private boolean replaceStoragePermissions;

}