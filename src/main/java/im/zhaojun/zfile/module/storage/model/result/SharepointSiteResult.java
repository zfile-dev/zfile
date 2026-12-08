package im.zhaojun.zfile.module.storage.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.springframework.aot.hint.annotation.RegisterReflectionForBinding;

/**
 * Sharepoint 站点信息
 *
 * @author zhaojun
 */
@Data
@Schema(description = "SharePoint 站点结果类")
@RegisterReflectionForBinding
public class SharepointSiteResult {

    @Schema(title="站点 id")
    private String id;

    @Schema(title="站点名称")
    private String displayName;

    @Schema(title="站点地址")
    private String webUrl;

}