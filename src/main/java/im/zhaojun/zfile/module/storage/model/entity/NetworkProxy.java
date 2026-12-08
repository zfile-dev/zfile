package im.zhaojun.zfile.module.storage.model.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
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
 * 网络出站代理配置。
 *
 * @author zhaojun
 */
@Data
@Schema(description = "网络出站代理")
@TableName(value = "network_proxy")
public class NetworkProxy implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    @Schema(title = "ID, 新增无需填写", example = "1")
    private Integer id;


    @TableField(value = "`name`")
    @Schema(title = "代理名称", example = "香港节点-HTTP")
    private String name;


    @TableField(value = "`type`")
    @Schema(title = "代理协议", example = "HTTP", description = "HTTP / SOCKS")
    private String type;


    @TableField(value = "`host`")
    @Schema(title = "代理主机 IP / 域名", example = "127.0.0.1")
    private String host;


    @TableField(value = "`port`")
    @Schema(title = "代理端口", example = "7890")
    private Integer port;


    @TableField(value = "`username`", updateStrategy = FieldStrategy.ALWAYS)
    @Schema(title = "代理认证用户名, 无认证则留空")
    private String username;


    @TableField(value = "`password`", updateStrategy = FieldStrategy.ALWAYS)
    @Schema(title = "代理认证密码, 无认证则留空")
    private String password;


    @TableField(value = "`remark`", updateStrategy = FieldStrategy.ALWAYS)
    @Schema(title = "备注")
    private String remark;


    @TableField(value = "create_time", fill = FieldFill.INSERT)
    @Schema(title = "创建时间")
    private Date createTime;


    @TableField(value = "update_time", fill = FieldFill.UPDATE)
    @Schema(title = "更新时间")
    private Date updateTime;

}