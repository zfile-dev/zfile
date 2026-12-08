package im.zhaojun.zfile.module.registration.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import im.zhaojun.zfile.module.registration.service.EmailCodeEngine;
import lombok.Data;

import java.util.Date;

@Data
@TableName("registration_email_code")
public class RegistrationEmailCode implements EmailCodeEngine.Record {

    @TableId(type = IdType.AUTO)
    private Integer id;

    private String email;

    private String requestToken;

    private String codeHash;

    private String codeSalt;

    private String status;

    private Date expiresAt;

    private Integer attemptCount;

    private String requestIp;

    private Date lastSendAt;

    private Date consumedAt;

}