package im.zhaojun.zfile.module.storage.model.request.operator;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 新建文件请求参数.
 *
 * @author zhaojun
 */
@Data
@Schema(description = "新建文件请求类")
public class NewFileRequest {

    @Schema(title = "存储源 key", requiredMode = Schema.RequiredMode.REQUIRED, example = "local")
    @NotBlank(message = "存储源 key 不能为空")
    private String storageKey;

    @Schema(title = "请求路径", requiredMode = Schema.RequiredMode.REQUIRED, example = "/", description = "表示在哪个文件夹下创建文件")
    @NotNull(message = "请求路径不能为空")
    private String path = "/";

    @Schema(title = "新建文件基础名称", requiredMode = Schema.RequiredMode.REQUIRED, example = "readme", description = "不包含扩展名")
    @NotBlank(message = "新建文件名称不能为空")
    @Pattern(regexp = "^[^/\\\\]+$", message = "新建文件名称不能包含路径分隔符")
    @Size(max = 200, message = "新建文件名称不能超过 200 个字符")
    private String name;

    @Schema(title = "模板类型", requiredMode = Schema.RequiredMode.REQUIRED, example = "TXT",
            description = "支持 TXT、JSON、MARKDOWN、DOCX、XLSX、PPTX")
    @NotBlank(message = "模板类型不能为空")
    private String templateType;

    @Schema(title = "文件夹密码, 如果文件夹需要密码才能访问，则支持请求密码", example = "123456")
    private String password;

}