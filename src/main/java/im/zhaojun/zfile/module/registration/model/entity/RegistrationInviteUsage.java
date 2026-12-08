package im.zhaojun.zfile.module.registration.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

@Data
@TableName("registration_invite_usage")
public class RegistrationInviteUsage {

    @TableId(type = IdType.AUTO)
    private Integer id;

    private Integer inviteCodeId;

    private Integer userId;

    private String email;

    private String requestIp;

    private Date usedAt;

}