package im.zhaojun.zfile.module.storage.model.request;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;

/**
 * 目录规则效果预览请求的公共字段.
 *
 * @author zhaojun
 */
@Getter
@Setter
@Schema(title = "目录规则效果预览请求")
public class FolderRulePreviewRequest implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @NotNull
    @Schema(title = "预览身份的用户 ID", requiredMode = Schema.RequiredMode.REQUIRED, example = "2")
    private Integer userId;

    @Schema(title = "相对预览用户根路径的目录", example = "/docs")
    private String path;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    @Schema(title = "判断规则生效时间的时间点, 为空表示当前时间", example = "2026-10-20 00:00:00")
    private Date at;

}