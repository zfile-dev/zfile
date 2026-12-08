package im.zhaojun.zfile.module.share.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "批量删除分享请求")
public class BatchDeleteShareRequest {

    @Schema(title = "分享 key 集合")
    @NotEmpty(message = "批量删除分享 key 不能为空")
    private List<@NotBlank(message = "分享 key 不能为空") String> shareKeys;

}