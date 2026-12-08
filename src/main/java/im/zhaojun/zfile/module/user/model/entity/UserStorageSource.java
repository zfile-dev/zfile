package im.zhaojun.zfile.module.user.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.util.Set;

@Data
@TableName(value = "user_storage_source")
public class UserStorageSource implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    @TableField(value = "user_id")
    private Integer userId;

    @TableField(value = "storage_source_id")
    private Integer storageSourceId;

    @io.swagger.v3.oas.annotations.media.Schema(description = "仅新用户默认权限可配置 ${userId}、${username}、${year}、${month}、${day}；从模板创建账号时固化路径。")
    @TableField(value = "root_path")
    private String rootPath;

    @TableField(value = "`enable`")
    private Boolean enable;

    @TableField(value = "proxy_limit_speed")
    private Integer proxyLimitSpeed;

    @TableField(value = "proxy_upload_limit_speed")
    private Integer proxyUploadLimitSpeed;

    @TableField(value = "`permissions`", typeHandler = im.zhaojun.zfile.core.config.mybatis.CollectionStrTypeHandler.class)
    private Set<String> permissions;

}