package im.zhaojun.zfile.module.registration.model.result;

import lombok.Data;

import java.util.Date;

/**
 * 邀请码批次管理结果。
 */
@Data
public class RegistrationInviteBatchResult {

    private Integer id;

    private String name;

    private String remark;

    private Integer maxUsesPerCode;

    private Date expiresAt;

    private Boolean enabled;

    private Integer createdBy;

    private Date createTime;

    private Date updateTime;

    private Integer codeCount;

    private Integer usedCount;

    private Integer maxUseCount;

    private Boolean exhausted;

}