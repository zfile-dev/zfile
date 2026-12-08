package im.zhaojun.zfile.module.registration.model.result;

import lombok.Data;

import java.util.Date;

/**
 * 邀请码使用记录管理结果。
 */
@Data
public class RegistrationInviteUsageResult {

    private Integer userId;

    private String username;

    private String nickname;

    private String email;

    private Date usedAt;

    private Boolean userExists;

}