package im.zhaojun.zfile.module.user.model.request;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;
import java.util.Set;

@Data
@Schema(description = "存储源视角保存用户权限请求")
public class SaveStorageUserPermissionRequest {

    @Schema(title = "存储源 ID")
    private Integer storageSourceId;

    @Schema(title = "用户权限列表")
    private List<Item> userPermissionList;

    /**
     * 单个用户对该存储源的权限项.
     */
    @Data
    @Schema(description = "存储源视角用户权限项")
    public static class Item {

        @Schema(title = "用户 ID")
        private Integer userId;

        @Schema(title = "允许访问的基础路径", description = "仅新用户默认权限支持 ${userId}、${username}、${year}、${month}、${day}；从模板创建账号时固化。")
        private String rootPath;

        @Schema(title = "是否启用")
        private Boolean enable;

        @Schema(title = "代理下载限速", description = "单位 KB/s, null 表示继承, 0 表示不限速, 正数覆盖存储源默认值")
        private Integer proxyLimitSpeed;

        @Schema(title = "代理上传限速", description = "单位 KB/s, null 表示继承, 0 表示不限速, 正数覆盖存储源默认值")
        private Integer proxyUploadLimitSpeed;

        @Schema(title = "权限列表")
        private Set<String> permissions;

    }

}