package im.zhaojun.zfile.module.filter.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 过滤规则效果预览结果.
 *
 * @author zhaojun
 */
@Data
@Schema(title = "过滤规则效果预览结果")
public class FilterConfigPreviewDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(title = "当前目录, 相对预览用户根路径")
    private String path;

    @Schema(title = "预览用户在存储源中的根路径")
    private String rootPath;

    @Schema(title = "当前目录超过返回上限时为 true")
    private boolean truncated;

    @Schema(title = "预览用户拥有忽略隐藏权限时为 true, 此时规则不对其生效")
    private boolean exempt;

    @Schema(title = "当前目录本身的判断结果, 根目录为空")
    private FilterConfigPreviewItemDTO current;

    @Schema(title = "当前目录下的内容")
    private List<FilterConfigPreviewItemDTO> items = new ArrayList<>();

}