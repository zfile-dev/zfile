package im.zhaojun.zfile.module.user.model.entity;

import com.baomidou.mybatisplus.annotation.*;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * 用户双因素认证实体类
 *
 * @author zhaojun
 */
@Data
@TableName(value = "user_2fa", autoResultMap = true)
@Schema(description = "用户双因素认证")
public class User2FA implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    @Schema(title = "主键 ID")
    private Integer id;

    @TableField(value = "user_id")
    @Schema(title = "用户 ID")
    private Integer userId;

    @TableField(value = "secret")
    @Schema(title = "2FA 密钥")
    private String secret;

    @TableField(value = "enabled")
    @Schema(title = "是否启用")
    private Boolean enabled;

    @TableField(value = "created_at")
    @Schema(title = "创建时间")
    private Date createdAt;

    @TableField(value = "updated_at")
    @Schema(title = "更新时间")
    private Date updatedAt;

}