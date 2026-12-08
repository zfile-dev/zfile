package im.zhaojun.zfile.module.filter.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import im.zhaojun.zfile.module.filter.model.enums.FilterConfigHiddenModeEnum;
import im.zhaojun.zfile.module.storage.model.enums.StorageRuleMatchModeEnum;
import im.zhaojun.zfile.module.storage.service.StorageRuleMatcher;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * 存储源过滤配置 entity
 *
 * @author zhaojun
 */
@Data
@Schema(title="存储源过滤配置")
@TableName(value = "filter_config")
public class FilterConfig implements Serializable, StorageRuleMatcher.Rule {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    @Schema(title = "ID, 新增无需填写", example = "1")
    private Integer id;


    @TableField(value = "storage_id")
    @Schema(title = "存储源 ID", requiredMode = Schema.RequiredMode.REQUIRED, example = "1")
    private Integer storageId;


    @TableField(value = "expression")
    @Schema(title = "过滤表达式", requiredMode = Schema.RequiredMode.REQUIRED, example = "/*.png")
    private String expression;


    @TableField(value = "description")
    @Schema(title = "表达式描述", requiredMode = Schema.RequiredMode.REQUIRED, example = "用来辅助记忆表达式")
    private String description;


    @TableField(value = "mode")
    @Schema(title = "模式", requiredMode = Schema.RequiredMode.REQUIRED, example = "隐藏模式，仅隐藏: hidden, 隐藏后不可访问: inaccessible, 隐藏后不可下载: disable_download")
    private FilterConfigHiddenModeEnum mode;

    @TableField(value = "match_mode")
    @Schema(title = "匹配模式", example = "FOLDER_AND_DESCENDANTS")
    private StorageRuleMatchModeEnum matchMode;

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