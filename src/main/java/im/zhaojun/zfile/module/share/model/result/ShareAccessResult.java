package im.zhaojun.zfile.module.share.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
@Schema(description = "分享访问提示")
public class ShareAccessResult {

    @Schema(title = "分享链接 key")
    private String shareKey;

    @Schema(title = "是否需要密码")
    private Boolean needPassword;

}