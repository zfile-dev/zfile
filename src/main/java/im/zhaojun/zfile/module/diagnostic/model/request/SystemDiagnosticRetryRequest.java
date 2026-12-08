package im.zhaojun.zfile.module.diagnostic.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.List;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "诊断项重试请求")
public class SystemDiagnosticRetryRequest {

    @NotBlank(message = "诊断任务 ID 不能为空")
    @Schema(description = "诊断任务 ID")
    private String taskId;

    @Schema(description = "待重试的诊断项标识，为空时不做任何处理")
    private List<String> keys;

}