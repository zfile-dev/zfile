package im.zhaojun.zfile.module.update.model;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "更新内容分组")
public class UpdateSection {

    @Schema(description = "分组标题", example = "新功能")
    private String title;

    @Schema(description = "普通更新内容条目")
    private List<String> items = new ArrayList<>();

}