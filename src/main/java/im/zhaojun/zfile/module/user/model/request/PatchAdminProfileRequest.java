package im.zhaojun.zfile.module.user.model.request;

import im.zhaojun.zfile.module.user.model.entity.UserStorageSource;
import lombok.Data;

import java.util.List;
import java.util.Set;

/**
 * 内置管理员安全资料补丁，仅允许更新非账户身份与非认证类字段。
 */
@Data
public class PatchAdminProfileRequest {

    private String nickname;

    private Set<String> defaultPermissions;

    private List<UserStorageSource> userStorageSourceList;

    private boolean replaceStoragePermissions;

    private String adminLoginRedirect;

}