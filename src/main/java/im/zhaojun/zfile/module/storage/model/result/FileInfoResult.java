package im.zhaojun.zfile.module.storage.model.result;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;

/**
 * 文件列表信息结果类
 *
 * @author zhaojun
 */
@Data
@Schema(title="文件列表信息结果类")
@AllArgsConstructor
public class FileInfoResult {

    @Schema(title="文件列表")
    private List<FileItemResult> files;

    @Schema(title="当前目录密码路径表达式")
    private String passwordPattern;

    @Schema(title = "目录缓存状态", description = "未启用目录缓存或不向当前用户展示时不返回")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private DirectoryCacheInfoResult cache;

    @Schema(title = "未签发链接的文件可用 urlNames 按需获取")
    @JsonInclude(JsonInclude.Include.NON_DEFAULT)
    private boolean deferredUrls;

}