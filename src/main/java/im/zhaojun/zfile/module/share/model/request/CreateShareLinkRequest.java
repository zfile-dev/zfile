package im.zhaojun.zfile.module.share.model.request;

import com.fasterxml.jackson.annotation.JsonFormat;
import im.zhaojun.zfile.module.share.model.dto.ShareEntryDTO;
import im.zhaojun.zfile.module.share.model.dto.SharePermissionDTO;
import im.zhaojun.zfile.module.share.model.enums.ShareTypeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.Date;
import java.util.List;

/**
 * @author zhaojun
 */
@Data
@Schema(description = "创建分享链接请求")
public class CreateShareLinkRequest {

    @Schema(title = "存储源 key", requiredMode = Schema.RequiredMode.REQUIRED, example = "local")
    @NotBlank(message = "存储源 key 不能为空")
    private String storageKey;

    @Schema(title = "分享所在目录", requiredMode = Schema.RequiredMode.REQUIRED, example = "/documents")
    @NotBlank(message = "分享目录不能为空")
    private String sharePath;

    @Schema(title = "分享条目列表", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotEmpty(message = "分享条目不能为空")
    private List<@NotNull(message = "分享条目不能为空") @Valid ShareEntryDTO> shareEntries;

    @Schema(title = "分享密码（可选）", example = "123456")
    private String password;

    @Schema(title = "过期时间（可选）", example = "2024-12-31 23:59:59")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date expireDate;

    @Schema(title = "分享类型", example = "FOLDER")
    @NotNull(message = "分享类型不能为空")
    private ShareTypeEnum shareType;

    @Schema(title = "自定义分享 key（可选）", description = "如果不提供则自动生成", example = "my-custom-key")
    private String shareKey;

    @Schema(title = "是否忽略分享范围内的文件夹密码", description = "需要用户拥有「允许创建忽略文件夹密码的分享」权限；无权限时服务端会自动降级为 false", example = "true")
    private Boolean ignoreFolderPassword;

    @Schema(title = "分享权限（可选）", description = "不传时取创建者在该存储源拥有的预览、下载、批量下载和打包下载权限；传入时不能超出创建者拥有的权限")
    @Valid
    private SharePermissionDTO permission;

}