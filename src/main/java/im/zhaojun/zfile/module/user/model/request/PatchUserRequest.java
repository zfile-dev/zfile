package im.zhaojun.zfile.module.user.model.request;

import im.zhaojun.zfile.module.user.model.entity.UserStorageSource;
import lombok.Data;

import java.util.List;
import java.util.Set;

/**
 * 普通用户局部更新补丁。省略的字段保留原值，{@code userStorageSourceList} 显式传空列表时清空授权。
 */
@Data
public class PatchUserRequest {

    private String username;

    private String nickname;

    private String email;

    private Boolean emailVerified;

    private String password;

    private Boolean enable;

    private Set<String> defaultPermissions;

    private List<UserStorageSource> userStorageSourceList;

}