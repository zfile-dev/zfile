package im.zhaojun.zfile.module.storage.model.result;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.springframework.aot.hint.annotation.RegisterReflectionForBinding;

import java.util.Date;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "Sharepoint 网站 list 列表")
@RegisterReflectionForBinding
public class SharepointSiteListResult {

    @Schema(title="站点目录 id")
    private String id;

    @Schema(title="站点目录名称")
    private String displayName;

    @Schema(title="站点目录创建时间")
    private Date createdDateTime;

    @Schema(title="站点目录地址")
    private String webUrl;

}