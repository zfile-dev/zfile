package im.zhaojun.zfile.module.mail.model.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import im.zhaojun.zfile.module.mail.model.enums.MailSecurityMode;
import lombok.Data;

import java.util.Date;

@Data
@TableName("mail_config")
public class MailConfig {

    @TableId(type = IdType.INPUT)
    private Integer id;

    private String host;

    private Integer port;

    private String username;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String password;

    private String fromAddress;

    private String fromName;

    private MailSecurityMode securityMode;

    private Integer connectionTimeoutMs;

    private Integer readTimeoutMs;

    private Integer writeTimeoutMs;

    private Date updateTime;

}