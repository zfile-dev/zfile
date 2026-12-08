package im.zhaojun.zfile.module.share.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.aot.hint.annotation.RegisterReflectionForBinding;

/**
 * 分享权限。预览和下载都不允许时，分享页只能浏览文件列表，服务端不签发文件内容地址；
 * 下载、批量下载和打包下载只控制分享页的下载入口，批量下载和打包下载要求同时允许下载。
 *
 * @author zhaojun
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "分享权限")
@RegisterReflectionForBinding
public class SharePermissionDTO {

    @Schema(title = "允许预览", requiredMode = Schema.RequiredMode.REQUIRED, example = "true")
    @NotNull(message = "是否允许预览不能为空")
    private Boolean preview;

    @Schema(title = "允许下载", requiredMode = Schema.RequiredMode.REQUIRED, example = "true")
    @NotNull(message = "是否允许下载不能为空")
    private Boolean download;

    @Schema(title = "允许批量下载", requiredMode = Schema.RequiredMode.REQUIRED, example = "false")
    @NotNull(message = "是否允许批量下载不能为空")
    private Boolean batchDownload;

    @Schema(title = "允许打包下载", requiredMode = Schema.RequiredMode.REQUIRED, example = "false")
    @NotNull(message = "是否允许打包下载不能为空")
    private Boolean packageDownload;

}