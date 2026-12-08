package im.zhaojun.zfile.module.registration.model.result;

import lombok.Data;

import java.util.Date;

/**
 * 邀请码管理结果。
 */
@Data
public class RegistrationInviteCodeResult {

    private Integer id;

    private Integer batchId;

    private String code;

    private String maskedCode;

    private Integer usedCount;

    private Integer maxUses;

    private Boolean revoked;

    private Boolean exhausted;

    private Date lastUsedAt;

}