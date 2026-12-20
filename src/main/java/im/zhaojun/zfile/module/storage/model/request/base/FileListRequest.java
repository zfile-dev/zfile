package im.zhaojun.zfile.module.storage.model.request.base;

import im.zhaojun.zfile.core.validation.StringListValue;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 获取文件夹下文件列表请求参数
 *
 * @author zhaojun
 */
@Data
@Schema(description = "获取文件夹下文件列表请求类")
public class FileListRequest {

    @Schema(title = "存储源 key", requiredMode = Schema.RequiredMode.REQUIRED, example = "local")
    @NotBlank(message = "存储源 key 不能为空")
    private String storageKey;

    @Schema(title = "请求路径", example = "/")
    private String path;

    @Schema(title = "文件夹密码, 如果文件夹需要密码才能访问，则支持请求密码", example = "123456")
    private String password;

    @Schema(title = "仅列出当前用户可见的子文件夹")
    private boolean foldersOnly;

    @Schema(title = "大目录允许仅为首批条目签发链接")
    private boolean deferUrls;

    @Schema(title = "按名称补取当前目录中的文件链接，单次最多 200 个文件")
    @Size(min = 1, max = 200)
    private List<@NotEmpty String> urlNames;

    @StringListValue(message = "排序字段参数异常，只能是 name、size、time", vals = {"name", "size", "time"})
    private String orderBy;

    @StringListValue(message = "排序顺序参数异常，只能是 asc 或 desc", vals = {"asc", "desc"})
    private String orderDirection;

}