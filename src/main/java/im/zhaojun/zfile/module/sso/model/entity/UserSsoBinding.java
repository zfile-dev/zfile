package im.zhaojun.zfile.module.sso.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * 用户 SSO 外部账号绑定。
 */
@Data
@TableName("user_sso_binding")
public class UserSsoBinding implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    @TableField("user_id")
    private Integer userId;

    @TableField("sso_config_id")
    private Integer ssoConfigId;

    @TableField("issuer")
    private String issuer;

    @TableField("subject")
    private String subject;

    @TableField("external_username")
    private String externalUsername;

    @TableField("external_email")
    private String externalEmail;

    @TableField("display_name")
    private String displayName;

    @TableField("avatar")
    private String avatar;

    @TableField("created_at")
    private Date createdAt;

    @TableField("updated_at")
    private Date updatedAt;

    @TableField("last_login_at")
    private Date lastLoginAt;

}