package im.zhaojun.zfile.module.permission.model.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import im.zhaojun.zfile.core.config.mybatis.CollectionStrTypeHandler;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import java.util.Set;

/**
 * 权限快捷模板。
 *
 * @author zhaojun
 */
@Data
@Schema(description = "权限快捷模板")
@TableName(value = "permission_template", autoResultMap = true)
public class PermissionTemplate implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    @Schema(title = "ID, 新增无需填写", example = "1")
    private Integer id;

    @TableField(value = "`name`")
    @Schema(title = "模板名称", example = "只读可下载")
    private String name;

    @TableField(value = "`permissions`", updateStrategy = FieldStrategy.ALWAYS,
            typeHandler = CollectionStrTypeHandler.class)
    @Schema(title = "权限集合")
    private Set<String> permissions;

    @TableField(value = "create_time", fill = FieldFill.INSERT)
    @Schema(title = "创建时间")
    private Date createTime;

    @TableField(value = "update_time", fill = FieldFill.UPDATE)
    @Schema(title = "更新时间")
    private Date updateTime;

}