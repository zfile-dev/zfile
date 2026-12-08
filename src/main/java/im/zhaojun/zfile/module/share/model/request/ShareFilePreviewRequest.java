package im.zhaojun.zfile.module.share.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
@Schema(description = "获取分享文件预览地址请求")
public class ShareFilePreviewRequest {

    @NotBlank(message = "分享链接 key 不能为空")
    private String shareKey;

    @NotBlank(message = "文件路径不能为空")
    private String path;

    private String sharePassword;

    private String folderPassword;

}