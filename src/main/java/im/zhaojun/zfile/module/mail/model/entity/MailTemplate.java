package im.zhaojun.zfile.module.mail.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import im.zhaojun.zfile.module.mail.model.enums.MailTemplateType;
import lombok.Data;

import java.util.Date;

@Data
@TableName("mail_template")
public class MailTemplate {

    @TableId(type = IdType.AUTO)
    private Integer id;

    private MailTemplateType type;

    private String subject;

    private String htmlContent;

    private String textContent;

    private Date updateTime;

}