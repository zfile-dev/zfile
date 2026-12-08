package im.zhaojun.zfile.module.link.model.request;

import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

/**
 * @author zhaojun
 */
@Data
public class BatchDeleteRequest {

    @NotEmpty(message = "批量删除 ID 不能为空")
    private List<Integer> ids;

}