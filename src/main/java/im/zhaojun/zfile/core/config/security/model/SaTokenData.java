package im.zhaojun.zfile.core.config.security.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * Sa-Token 数据库存储实体。
 *
 * @author zhaojun
 */
@Data
@TableName(value = "sa_token_data")
public class SaTokenData implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "key_name", type = IdType.INPUT)
    private String keyName;

    @TableField(value = "value_text")
    private String valueText;

    @TableField(value = "value_type")
    private String valueType;

    @TableField(value = "expire_time")
    private Long expireTime;

    @TableField(value = "create_time")
    private Date createTime;

    @TableField(value = "update_time")
    private Date updateTime;

}