package im.zhaojun.zfile.module.filter.model.request;

import com.fasterxml.jackson.annotation.JsonFormat;
import im.zhaojun.zfile.module.filter.model.entity.FilterConfig;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import java.util.List;

/**
 * 过滤规则效果预览请求.
 *
 * @author zhaojun
 */
@Data
@Schema(title = "过滤规则效果预览请求")
public class FilterConfigPreviewRequest implements Serializable {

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

    @NotNull
    @Schema(title = "参与预览的规则, 可包含未保存的修改", requiredMode = Schema.RequiredMode.REQUIRED)
    private List<FilterConfig> rules;

}