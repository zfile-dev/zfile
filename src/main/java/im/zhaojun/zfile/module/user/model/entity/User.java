package im.zhaojun.zfile.module.user.model.entity;

import com.baomidou.mybatisplus.annotation.*;
import com.fasterxml.jackson.annotation.JsonIgnore;
import im.zhaojun.zfile.core.config.mybatis.CollectionStrTypeHandler;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;
import java.util.Set;

@Data
@TableName(value = "`user`", autoResultMap = true)
public class User implements Serializable {

    private String loginPolicy;

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    @TableField(value = "`username`")
    private String username;

    @TableField(value = "`nickname`")
    private String nickname;

    @TableField(value = "`email`")
    private String email;

    @TableField(value = "email_verified")
    private Boolean emailVerified;

    @TableField(value = "pending_email")
    private String pendingEmail;

    @TableField(value = "`password`")
    @JsonIgnore
    private String password;

    @Schema(title="盐")
    @JsonIgnore
    private String salt;

    @TableField(value = "`enable`")
    private Boolean enable;

    @TableField(value = "create_time", fill = FieldFill.INSERT)
    private Date createTime;

    @TableField(value = "update_time", fill = FieldFill.UPDATE)
    private Date updateTime;

    @TableField(value = "default_permissions", typeHandler = CollectionStrTypeHandler.class)
    private Set<String> defaultPermissions;

    @Schema(title = "密码最后修改时间")
    @TableField(value = "password_update_time")
    private Date passwordUpdateTime;

    @Schema(title = "历史密码(JSON)")
    @TableField(value = "password_history")
    @JsonIgnore
    private String passwordHistory;

    /**
     * 判断用户是否存在且已启用；enable 为 null 按禁用处理。
     *
     * @param   user
     *          用户，可为 null
     * @return  用户不为 null 且 enable 为 true 时返回 true
     */
    public static boolean isEnabled(User user) {
        return user != null && Boolean.TRUE.equals(user.getEnable());
    }

}