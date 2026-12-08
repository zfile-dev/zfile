package im.zhaojun.zfile.module.user.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "用户存储源授权根路径浏览请求")
public class BrowseUserStorageRootPathRequest {

    @Schema(title = "要浏览的相对路径，不传或为空表示存储源基础目录", example = "/")
    private String path;

}