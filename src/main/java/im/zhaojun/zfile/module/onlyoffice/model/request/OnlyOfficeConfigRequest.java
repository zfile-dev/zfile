package im.zhaojun.zfile.module.onlyoffice.model.request;

import im.zhaojun.zfile.core.util.StringUtils;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "OnlyOffice 配置请求参数")
public class OnlyOfficeConfigRequest {

    @Schema(title = "存储源 key", requiredMode = Schema.RequiredMode.REQUIRED, example = "local")
    @NotBlank(message = "存储源 key 不能为空")
    private String storageKey;

    @Schema(title = "文件路径", example = "/docs/report.docx")
    private String path;

    @Schema(title = "目录密码", example = "123456")
    private String password;

    /**
     * path 为空时取根路径 "/"，并规整重复斜杠。
     */
    public void handleDefaultValue() {
        path = StringUtils.concat(path);
    }

}