package im.zhaojun.zfile.module.password.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import im.zhaojun.zfile.module.password.model.enums.PasswordMatchModeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import com.fasterxml.jackson.annotation.JsonFormat;
import im.zhaojun.zfile.module.storage.service.StorageRuleMatcher;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * 密码设置 entity
 *
 * @author zhaojun
 */
@Data
@Schema(title="密码设置")
@TableName(value = "password_config")
public class PasswordConfig implements Serializable, StorageRuleMatcher.Rule {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    @Schema(title = "ID, 新增无需填写", example = "1")
    private Integer id;


    @TableField(value = "storage_id")
    @Schema(title = "存储源 ID", requiredMode = Schema.RequiredMode.REQUIRED, example = "1")
    private Integer storageId;


    @TableField(value = "expression")
    @Schema(title = "密码文件夹表达式", requiredMode = Schema.RequiredMode.REQUIRED, example = "/*.png")
    private String expression;


    @TableField(value = "password")
    @Schema(title = "密码值", requiredMode = Schema.RequiredMode.REQUIRED, example = "123456")
    private String password;


    @TableField(value = "description")
    @Schema(title = "表达式描述", requiredMode = Schema.RequiredMode.REQUIRED, example = "用来辅助记忆表达式")
    private String description;


    @TableField(value = "match_mode")
    @Schema(title = "匹配模式", example = "FOLDER_AND_DESCENDANTS")
    private PasswordMatchModeEnum matchMode;


    @TableField(value = "match_target")
    @Schema(title = "匹配目标", example = "/docs")
    private String matchTarget;


    @TableField(value = "effective_start_time")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    @Schema(title = "生效起始时间, 为空表示无起始限制", example = "2026-06-08 00:00:00")
    private Date effectiveStartTime;


    @TableField(value = "effective_end_time")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    @Schema(title = "生效结束时间, 为空表示永不过期", example = "2026-12-31 23:59:59")
    private Date effectiveEndTime;

}