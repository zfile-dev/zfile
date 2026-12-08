package im.zhaojun.zfile.module.registration.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

@Data
@TableName("registration_invite_code")
public class RegistrationInviteCode {

    @TableId(type = IdType.AUTO)
    private Integer id;

    private Integer batchId;

    private String code;

    private String codeHash;

    private String maskedCode;

    private Integer usedCount;

    private Boolean revoked;

    private Date lastUsedAt;

}