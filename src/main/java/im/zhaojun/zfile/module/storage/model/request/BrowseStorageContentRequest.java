package im.zhaojun.zfile.module.storage.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "已保存存储源内容浏览请求")
public class BrowseStorageContentRequest {

    @Schema(title = "用户可见路径", example = "/docs")
    private String path;

    @Schema(title = "模拟用户授权根路径", example = "/users/alice")
    private String rootPath;

    @Schema(title = "是否包含文件", example = "true")
    private Boolean includeFiles;

}