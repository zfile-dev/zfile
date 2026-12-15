package im.zhaojun.zfile.module.registration.model.result;

import com.fasterxml.jackson.annotation.JsonFormat;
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

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date expiresAt;

    private Boolean enabled;

    private Integer createdBy;

    private Date createTime;

    private Date updateTime;

    private Integer codeCount;

    private Integer usedCount;

    private Integer maxUseCount;

    /** 未撤销邀请码的剩余次数，批次启用和到期状态另行判断。 */
    private Integer remainingUses;

    private Boolean exhausted;

}