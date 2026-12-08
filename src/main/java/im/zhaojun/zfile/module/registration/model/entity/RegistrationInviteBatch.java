package im.zhaojun.zfile.module.registration.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

@Data
@TableName("registration_invite_batch")
public class RegistrationInviteBatch {

    @TableId(type = IdType.AUTO)
    private Integer id;

    private String name;

    private String remark;

    private Integer maxUsesPerCode;

    private Date expiresAt;

    private Boolean enabled;

    private Integer createdBy;

    private Date createTime;

    private Date updateTime;

}