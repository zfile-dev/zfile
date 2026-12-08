package im.zhaojun.zfile.module.user.model.response;

import im.zhaojun.zfile.module.user.model.dto.StorageUserPermissionItemDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 存储源视角权限分配页回显.
 *
 * @author zhaojun
 */
@Data
@Builder
@Schema(description = "存储源视角权限分配回显")
public class StorageUserPermissionResponse implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(title = "存储源 ID")
    private Integer storageSourceId;

    @Schema(title = "存储源名称")
    private String storageSourceName;

    @Schema(title = "是否开启搜索", description = "未开启时用户的搜索权限不生效")
    private Boolean searchEnable;

    @Schema(title = "是否可配置代理下载限速", description = "仅存储源当前走服务端代理下载时为 true, 同存储源下所有用户一致")
    private Boolean proxyDownloadLimitConfigurable;

    @Schema(title = "是否可配置代理上传限速", description = "仅存储源当前走服务端代理上传时为 true, 同存储源下所有用户一致")
    private Boolean proxyUploadLimitConfigurable;

    @Schema(title = "存储源默认代理下载限速", description = "单位 KB/s，null 或小于等于 0 表示不限速，用户显式配置可覆盖")
    private Integer storageProxyLimitSpeed;

    @Schema(title = "存储源默认代理上传限速", description = "单位 KB/s，null 或小于等于 0 表示不限速，用户显式配置可覆盖")
    private Integer storageProxyUploadLimitSpeed;

    @Schema(title = "用户权限列表")
    private List<StorageUserPermissionItemDTO> userPermissionList;

}