package im.zhaojun.zfile.module.readme.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import im.zhaojun.zfile.module.readme.model.enums.ReadmeDisplayModeEnum;
import im.zhaojun.zfile.module.readme.model.enums.ReadmePathModeEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageRuleMatchModeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import com.fasterxml.jackson.annotation.JsonFormat;
import im.zhaojun.zfile.module.storage.service.StorageRuleMatcher;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * readme 文档配置 entity
 *
 * @author zhaojun
 */
@Data
@Schema(title="readme 文档配置")
@TableName(value = "`readme_config`")
public class ReadmeConfig implements Serializable, StorageRuleMatcher.Rule {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    @Schema(title = "ID, 新增无需填写", example = "1")
    private Integer id;


    @TableField(value = "`storage_id`")
    @Schema(title="存储源 ID")
    private Integer storageId;


    @TableField(value = "`description`")
    @Schema(title = "表达式描述", requiredMode = Schema.RequiredMode.REQUIRED, example = "用来辅助记忆表达式")
    private String description;


    @TableField(value = "`expression`")
    @Schema(title="路径表达式")
    private String expression;


    @TableField(value = "`readme_text`")
    @Schema(title="readme 文本内容, 支持 md 语法.")
    private String readmeText;

    @TableField(value = "`path_mode`")
    @Schema(title = "路径模式", requiredMode = Schema.RequiredMode.REQUIRED, example = "relative")
    private ReadmePathModeEnum pathMode;

    @TableField(value = "`display_mode`")
    @Schema(title = "显示模式", requiredMode = Schema.RequiredMode.REQUIRED, description = "top: 顶部显示, bottom: 底部显示, dialog: 弹窗显示", example = "top")
    private ReadmeDisplayModeEnum displayMode;

    @TableField(value = "`match_mode`")
    @Schema(title = "匹配模式", example = "FOLDER_AND_DESCENDANTS")
    private StorageRuleMatchModeEnum matchMode;

    @TableField(value = "`match_target`")
    @Schema(title = "匹配目标", example = "/docs")
    private String matchTarget;

    @TableField(value = "`effective_start_time`")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    @Schema(title = "生效起始时间, 为空表示无起始限制", example = "2026-06-08 00:00:00")
    private Date effectiveStartTime;

    @TableField(value = "`effective_end_time`")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    @Schema(title = "生效结束时间, 为空表示永不过期", example = "2026-12-31 23:59:59")
    private Date effectiveEndTime;

}