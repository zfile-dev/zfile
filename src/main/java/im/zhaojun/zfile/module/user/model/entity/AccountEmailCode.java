package im.zhaojun.zfile.module.user.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import im.zhaojun.zfile.module.registration.service.EmailCodeEngine;
import im.zhaojun.zfile.module.user.model.enums.AccountEmailCodePurpose;
import lombok.Data;

import java.util.Date;

@Data
@TableName("account_email_code")
public class AccountEmailCode implements EmailCodeEngine.Record {

    @TableId(type = IdType.AUTO)
    private Integer id;

    private AccountEmailCodePurpose purpose;

    private Integer userId;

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