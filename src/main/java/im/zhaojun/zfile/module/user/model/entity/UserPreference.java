package im.zhaojun.zfile.module.user.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * 用户个人偏好实体类。
 *
 * @author zhaojun
 */
@Data
@TableName(value = "user_preference")
@Schema(description = "用户个人偏好")
public class UserPreference implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    @Schema(title = "主键 ID")
    private Integer id;

    @TableField(value = "user_id")
    @Schema(title = "用户 ID")
    private Integer userId;

    @TableField(value = "preference_key")
    @Schema(title = "偏好键")
    private String preferenceKey;

    @TableField(value = "preference_value")
    @Schema(title = "偏好值 JSON")
    private String preferenceValue;

    @TableField(value = "create_time")
    @Schema(title = "创建时间")
    private Date createTime;

    @TableField(value = "update_time")
    @Schema(title = "更新时间")
    private Date updateTime;

}